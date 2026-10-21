"""Tests isolés de la logique métier, sans Ollama ni base ChromaDB.

Les fonctions sont chargées depuis l'AST pour éviter d'initialiser les stores
globaux de production. Les appels réseau et vectoriels sont simulés.
"""
import ast
import logging
import os
import secrets
import threading
from pathlib import Path
from types import SimpleNamespace
import unittest
from unittest.mock import AsyncMock, Mock
from unittest.mock import patch

APP = Path(__file__).resolve().parents[1] / "app"


class HTTPException(Exception):
    def __init__(self, status_code, detail):
        super().__init__(detail)
        self.status_code = status_code


async def run_in_threadpool(function, *args, **kwargs):
    return function(*args, **kwargs)


def load_functions(filename, names, namespace):
    tree = ast.parse((APP / filename).read_text(encoding="utf-8-sig"))
    nodes = []
    for node in tree.body:
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)) and node.name in names:
            node.decorator_list = []
            # FastAPI dependencies are tested separately; do not resolve them here.
            node.args.defaults = [ast.Constant(None) for _ in node.args.defaults]
            nodes.append(node)
    future = ast.ImportFrom(module="__future__", names=[ast.alias(name="annotations")], level=0)
    module = ast.fix_missing_locations(ast.Module(body=[future, *nodes], type_ignores=[]))
    exec(compile(module, str(APP / filename), "exec"), namespace)
    return namespace


def resolve(coroutine):
    """Run immediate mocked coroutines without opening a Windows event-loop socket."""
    try:
        coroutine.send(None)
    except StopIteration as result:
        return result.value
    finally:
        coroutine.close()
    raise AssertionError("Unexpected real asynchronous I/O in isolated test")


class DiagnosticFixture:
    def setUp(self):
        self.search = Mock(return_value=([], []))
        self.generate = AsyncMock(return_value="Réponse documentée")
        self.ns = load_functions("main.py", {
            "verifier_question", "chat_diagnostic", "preparer_contexte", "repondre_aux_manuels",
        }, dict(HTTPException=HTTPException, run_in_threadpool=run_in_threadpool,
                rechercher_sources_diagnostic=self.search, generer_avec_ollama=self.generate,
                OLLAMA_MODEL="test", logger=logging.getLogger("tests")))

    def request(self, question="  panne moteur  "):
        return SimpleNamespace(question=question, usine_id=2, equipment_id=7, equipment_code=" EQ-7 ")

    def test_diagnostic_without_sources(self):
        result = resolve(self.ns["chat_diagnostic"](self.request()))
        self.search.assert_called_once_with("panne moteur", 2, 7, "EQ-7")
        self.assertEqual(result["question"], "panne moteur")
        self.assertEqual(result["sources_pdf"], [])
        self.generate.assert_not_called()


class PdfDeletionTests(unittest.TestCase):
    def setUp(self):
        self.delete = Mock()
        self.index = Mock(return_value={"chunks": 3})
        self.ns = load_functions("main.py", {
            "supprimer_document_pdf", "executer_indexation_pdf", "effectuer_indexation_pdf",
        }, dict(pdf_mutation_lock=threading.RLock(), pdf_jobs_lock=threading.Lock(),
                deleted_pdf_documents=set(), pdf_jobs={"job": {
                    "status": "EN_ATTENTE", "document_id": 4, "equipment_id": 7, "usine_id": 2,
                }}, supprimer_pdf=self.delete, indexer_pdf=self.index,
                logger=logging.getLogger("tests")))

    def test_delete_cancels_queued_indexation(self):
        self.ns["supprimer_document_pdf"](4, 7, 2)
        self.ns["executer_indexation_pdf"]("job", b"%PDF-test", 4, 7, 2, "test.pdf")
        self.delete.assert_called_once_with(4, 7, 2)
        self.index.assert_not_called()
        self.assertEqual(self.ns["pdf_jobs"]["job"]["status"], "ANNULE")

    def test_failed_delete_does_not_mark_document_deleted(self):
        self.delete.side_effect = RuntimeError("Chroma unavailable")
        with self.assertRaises(RuntimeError):
            self.ns["supprimer_document_pdf"](4, 7, 2)
        self.assertEqual(self.ns["deleted_pdf_documents"], set())
        self.assertEqual(self.ns["pdf_jobs"]["job"]["status"], "EN_ATTENTE")

    def test_deletion_filter_is_scoped_to_document_equipment_and_factory(self):
        collection = Mock()
        ns = load_functions("equipment_pdf_rag.py", {"supprimer_pdf"}, {
            "pdf_store": SimpleNamespace(_collection=collection),
        })
        ns["supprimer_pdf"](4, 7, 2)
        collection.delete.assert_called_once_with(where={"$and": [
            {"usine_id": 2}, {"equipment_id": 7}, {"document_id": 4},
        ]})

    def test_delete_waits_for_running_indexation_then_removes_chunks(self):
        started = threading.Event()
        release = threading.Event()
        chunks = []
        def index(**kwargs):
            started.set()
            if not release.wait(3):
                raise RuntimeError("Test timed out")
            chunks.append("indexed")
        self.ns["indexer_pdf"] = index
        self.ns["supprimer_pdf"] = lambda *args: chunks.clear()
        worker = threading.Thread(target=self.ns["executer_indexation_pdf"],
            args=("job", b"%PDF-test", 4, 7, 2, "test.pdf"))
        worker.start()
        self.assertTrue(started.wait(3))
        deletion = threading.Thread(target=self.ns["supprimer_document_pdf"], args=(4, 7, 2))
        deletion.start()
        release.set()
        worker.join(3)
        deletion.join(3)
        self.assertFalse(worker.is_alive() or deletion.is_alive())
        self.assertEqual(chunks, [])
        self.assertEqual(self.ns["pdf_jobs"]["job"]["status"], "ANNULE")

class DiagnosticTests(DiagnosticFixture, unittest.TestCase):
    def test_diagnostic_uses_pdf_and_history(self):
        self.search.return_value = ([SimpleNamespace(page_content="Contrôler le filtre", metadata={
            "document_id": 4, "equipment_id": 7, "source": "manuel.pdf", "page": 3,
        })], [SimpleNamespace(page_content="Filtre remplacé", metadata={
            "activity_id": 9, "equipment": "EQ-7", "task_status": "DONE",
        })])
        result = resolve(self.ns["chat_diagnostic"](self.request()))
        prompt = self.generate.call_args.args[0]
        self.assertIn("[PDF1]", prompt)
        self.assertIn("[HIST1]", prompt)
        self.assertIn("panne moteur", prompt)
        self.assertEqual(result["sources_pdf"][0]["page"], 3)
        self.assertEqual(result["sources_interventions"][0]["activity_id"], 9)

    def test_empty_question_rejected_before_search(self):
        with self.assertRaises(HTTPException) as error:
            resolve(self.ns["chat_diagnostic"](self.request("   ")))
        self.assertEqual(error.exception.status_code, 400)
        self.search.assert_not_called()

    def test_manual_answer_uses_actual_context_and_references(self):
        search = Mock(return_value=[SimpleNamespace(page_content="Changer le filtre après 250 h", metadata={
            "document_id": 4, "equipment_id": 7, "source": "manuel.pdf", "page": 3,
        })])
        self.ns["rechercher_pdf"] = search
        result = resolve(self.ns["repondre_aux_manuels"](" filtre ", 2, 7))
        search.assert_called_once_with(question="filtre", usine_id=2, equipment_id=7)
        prompt = self.generate.call_args.args[0]
        self.assertIn("[Source 1] Manuel : manuel.pdf | Page : 3", prompt)
        self.assertIn("Changer le filtre après 250 h", prompt)
        self.assertNotIn("[HIST1]", prompt)
        self.assertEqual(result["sources"][0]["document_id"], 4)

    def test_no_manual_does_not_call_model(self):
        self.ns["rechercher_pdf"] = Mock(return_value=[])
        result = resolve(self.ns["repondre_aux_manuels"]("filtre", 2, 7))
        self.assertEqual(result["sources"], [])
        self.generate.assert_not_called()


class InternalSecurityTests(unittest.TestCase):
    def test_all_business_routes_require_internal_key(self):
        tree = ast.parse((APP / "main.py").read_text(encoding="utf-8-sig"))
        for node in tree.body:
            if not isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
                continue
            routes = [d for d in node.decorator_list if isinstance(d, ast.Call)
                      and isinstance(d.func, ast.Attribute) and isinstance(d.func.value, ast.Name)
                      and d.func.value.id == "app"]
            for route in routes:
                if route.args[0].value in ("/", "/health"):
                    continue
                self.assertTrue(any(isinstance(d, ast.Call) and isinstance(d.func, ast.Name)
                    and d.func.id == "Depends" and d.args[0].id == "verifier_cle_interne"
                    for d in node.args.defaults), node.name)

    def test_internal_key_is_required_and_checked(self):
        fn = load_functions("main.py", {"verifier_cle_interne"}, {
            "os": os, "secrets": secrets, "HTTPException": HTTPException,
        })["verifier_cle_interne"]
        with patch.dict(os.environ, {"AI_INTERNAL_KEY": "test-secret"}):
            fn("test-secret")
            for key in (None, "wrong-key"):
                with self.assertRaises(HTTPException) as error:
                    fn(key)
                self.assertEqual(error.exception.status_code, 403)
        with patch.dict(os.environ, {"AI_INTERNAL_KEY": ""}):
            with self.assertRaises(HTTPException) as error:
                fn("any")
            self.assertEqual(error.exception.status_code, 503)


if __name__ == "__main__":
    unittest.main()
