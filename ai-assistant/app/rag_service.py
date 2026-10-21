
import os

from langchain_ollama import OllamaEmbeddings
from langchain_chroma import Chroma
from langchain_core.documents import Document
from langchain_text_splitters import RecursiveCharacterTextSplitter


OLLAMA_URL = os.getenv("OLLAMA_URL", "http://ollama:11434")
EMBEDDING_MODEL = os.getenv("EMBEDDING_MODEL", "nomic-embed-text")
CHROMA_PATH = os.getenv("CHROMA_PATH", "/app/chroma_db")

embeddings = OllamaEmbeddings(
    model=EMBEDDING_MODEL,
    base_url=OLLAMA_URL
)

vector_store = Chroma(
    collection_name="smartmaint_test",
    embedding_function=embeddings,
    persist_directory=CHROMA_PATH
)


def test_indexation():

    document = Document(
        page_content=(
            "Le compresseur COMP-001 nécessite une "
            "inspection des filtres toutes les 250 heures. "
            "La maintenance préventive comprend aussi "
            "la vérification des vibrations."
        ),
        metadata={
            "source": "test_temporaire",
            "equipment": "COMP-001"
        }
    )

    splitter = RecursiveCharacterTextSplitter(
        chunk_size=500,
        chunk_overlap=50
    )

    chunks = splitter.split_documents([document])

    vector_store.add_documents(
        documents=chunks,
        ids=[f"smartmaint-test-{i}" for i in range(len(chunks))]
    )

    return {
        "status": "indexed",
        "chunks": len(chunks)
    }


def test_recherche(question: str):

    results = vector_store.similarity_search(
        question,
        k=2
    )

    return [
        {
            "content": doc.page_content,
            "source": doc.metadata.get("source")
        }
        for doc in results
    ]


from langchain_ollama import ChatOllama

llm = ChatOllama(
    model=os.getenv("OLLAMA_MODEL", "llama3.2"),
    base_url=OLLAMA_URL,
    temperature=0
)


def generer_reponse_rag(question: str):

    # 1. Rechercher les passages pertinents
    documents = vector_store.similarity_search(
        question,
        k=3
    )

    # 2. Vérifier qu'il existe des documents
    if not documents:
        return {
            "question": question,
            "answer": "Aucun document disponible pour répondre.",
            "sources": []
        }

    # 3. Construire le contexte documentaire
    contexte = "\n\n".join(
        doc.page_content
        for doc in documents
    )

    # 4. Préparer les instructions pour le LLM

    system_prompt = (
    "Tu es SmartMaint, un assistant IA spécialisé "
    "dans la maintenance industrielle. "

    "Réponds uniquement à partir des documents fournis. "

    "Si le document contient une information utile, "
    "commence par présenter cette information clairement. "

    "Distingue les informations précises des informations générales. "

    "Si une partie de la réponse manque, explique précisément "
    "ce qui n'est pas indiqué dans le document. "

    "Ne réponds pas simplement 'Je ne sais pas' "
    "lorsque le document contient des informations pertinentes. "

    "Si aucune information ne permet de répondre, "
    "indique que l'information n'est pas disponible. "

    "N'invente jamais de dates, de fréquences, "
    "de valeurs techniques ou de procédures. "

    "Réponds en français avec des phrases simples et précises."
)


    # 5. Envoyer le contexte et la question au LLM
    reponse = llm.invoke([
        ("system", system_prompt),
        (
            "human",
            f"Contexte documentaire :\n{contexte}\n\n"
            f"Question : {question}"
        )
    ])

    # 6. Retourner la réponse et les sources
    return {
        "question": question,
        "answer": reponse.content,
        "sources": [
            {
                "source": doc.metadata.get("source"),
                "equipment": doc.metadata.get("equipment")
            }
            for doc in documents
        ]
    }

# =====================================================
# RAG : HISTORIQUE REEL DES INTERVENTIONS SMARTMAINT
# =====================================================

interventions_store = Chroma(
    collection_name="smartmaint_interventions",
    embedding_function=embeddings,
    persist_directory=CHROMA_PATH
)


def indexer_interventions(interventions: list[dict]):

    documents = []
    ids = []

    for intervention in interventions:

        usine_id = intervention.get("usineId")
        activity_id = intervention.get("activityId")

        if usine_id is None or activity_id is None:
            raise ValueError("usineId et activityId sont obligatoires")

        contenu = (
            f"Equipement : {intervention.get('equipmentName')}\n"
            f"Code equipement : {intervention.get('equipmentCode')}\n"
            f"Probleme : {intervention.get('problemDescription')}\n"
            f"Intervention : {intervention.get('interventionDescription')}\n"
            f"Date : {intervention.get('performedDate')}\n"
            f"Statut tache : {intervention.get('taskStatus')}\n"
            f"Statut activite : {intervention.get('activityStatus')}\n"
            f"Reparation confirmee : "
            f"{intervention.get('repairSuccessConfirmed')}\n"
            f"Pieces utilisees : {intervention.get('spareParts')}"
        )

        documents.append(
            Document(
                page_content=contenu,
                metadata={
                    "source": "gmao_intervention",
                    "usine_id": int(usine_id),
                    "activity_id": int(activity_id),
                    "equipment": str(
                        intervention.get("equipmentCode") or ""
                    ),
                    "task_status": str(
                        intervention.get("taskStatus") or ""
                    )
                }
            )
        )

        ids.append(f"intervention-{usine_id}-{activity_id}")

    if documents:
        interventions_store.add_documents(
            documents=documents,
            ids=ids
        )

    return {
        "status": "indexed",
        "interventions": len(documents)
    }


def rechercher_interventions(question: str, usine_id: int):

    documents = interventions_store.similarity_search(
        question,
        k=5,
        filter={"usine_id": usine_id}
    )

    return [
        {
            "content": doc.page_content,
            "equipment": doc.metadata.get("equipment"),
            "activity_id": doc.metadata.get("activity_id"),
            "task_status": doc.metadata.get("task_status")
        }
        for doc in documents
    ]

def generer_reponse_interventions(question: str, usine_id: int):

    # 1. Rechercher les interventions de l'usine
    documents = interventions_store.similarity_search(
        question,
        k=5,
        filter={"usine_id": usine_id}
    )

    if not documents:
        return {
            "question": question,
            "answer": "Aucun historique d'intervention disponible pour cette usine.",
            "sources": []
        }

    # 2. Construire le contexte
    contexte = "\n\n".join(
        doc.page_content for doc in documents
    )

    # 3. Instructions pour Ollama
    instructions = (
        "Tu es SmartMaint, un assistant IA de maintenance industrielle. "
        "Réponds en français simple et précis. "
        "Utilise uniquement les interventions fournies. "
        "Privilégie les interventions directement liées à la question. "
        "Ne présente jamais une intervention CANCELED comme réalisée. "
        "Ne considère pas DONE ou ARCHIVED comme une preuve "
        "que la réparation a réussi. "
        "Si la réparation n'est pas confirmée, précise-le. "
        "Ne propose pas de procédure technique inventée. "
        "Si les documents ne répondent pas à la question, "
        "indique que l'information n'est pas disponible."
    )

    # 4. Générer la réponse
    reponse = llm.invoke([
        ("system", instructions),
        (
            "human",
            f"Historique des interventions :\n{contexte}\n\n"
            f"Question : {question}"
        )
    ])

    return {
        "question": question,
        "answer": reponse.content,
        "sources": [
            {
                "equipment": doc.metadata.get("equipment"),
                "activity_id": doc.metadata.get("activity_id"),
                "task_status": doc.metadata.get("task_status")
            }
            for doc in documents
        ]
    }
