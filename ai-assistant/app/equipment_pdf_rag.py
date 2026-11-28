
import logging
import time
import uuid
import io
import os

from pypdf import PdfReader
from langchain_chroma import Chroma
from langchain_core.documents import Document
from langchain_ollama import OllamaEmbeddings
from langchain_text_splitters import RecursiveCharacterTextSplitter

logger = logging.getLogger(__name__)
OLLAMA_URL = os.getenv("OLLAMA_URL", "http://ollama:11434")
EMBEDDING_MODEL = os.getenv("EMBEDDING_MODEL", "nomic-embed-text")
CHROMA_PATH = os.getenv("CHROMA_PATH", "/app/chroma_db")

embeddings = OllamaEmbeddings(
    model=EMBEDDING_MODEL,
    base_url=OLLAMA_URL,
)

pdf_store = Chroma(
    collection_name="smartmaint_equipment_documents",
    embedding_function=embeddings,
    persist_directory=CHROMA_PATH,
)


def indexer_pdf(
    pdf_bytes: bytes,
    document_id: int,
    equipment_id: int,
    usine_id: int,
    file_name: str,
):
    debut = time.perf_counter()

    logger.info(
        "RAG START document=%s equipment=%s",
        document_id, equipment_id
    )

    # 1. Extraction du PDF
    reader = PdfReader(io.BytesIO(pdf_bytes))
    documents = []

    for page_number, page in enumerate(reader.pages, start=1):
        texte = page.extract_text() or ""

        if texte.strip():
            documents.append(
                Document(
                    page_content=texte,
                    metadata={
                        "source": file_name,
                        "document_id": document_id,
                        "equipment_id": equipment_id,
                        "usine_id": usine_id,
                        "page": page_number,
                    },
                )
            )

        if page_number % 10 == 0:
            logger.info(
                "RAG EXTRACTION document=%s pages=%s/%s duree=%.1fs",
                document_id,
                page_number,
                len(reader.pages),
                time.perf_counter() - debut,
            )

    if not documents:
        raise ValueError("Aucun texte extractible dans ce PDF.")

    logger.info(
        "RAG EXTRACTION TERMINEE document=%s duree=%.1fs",
        document_id,
        time.perf_counter() - debut,
    )

    # 2. Découpage
    splitter = RecursiveCharacterTextSplitter(
        chunk_size=1000,
        chunk_overlap=150,
    )

    chunks = splitter.split_documents(documents)

    logger.info(
        "RAG CHUNKS document=%s nombre=%s",
        document_id,
        len(chunks),
    )

    # 3. Préparer une nouvelle version sans supprimer l'ancienne
    version = uuid.uuid4().hex

    for chunk in chunks:
        chunk.metadata["rag_version"] = version

    # 4. Indexation par lots
    batch_size = 20
    nouveaux_ids = []

    try:
        for start in range(0, len(chunks), batch_size):
            batch = chunks[start:start + batch_size]

            batch_ids = [
                f"pdf-{usine_id}-{document_id}-{version}-{i}"
                for i in range(start, start + len(batch))
            ]

            pdf_store.add_documents(
                documents=batch,
                ids=batch_ids,
            )

            nouveaux_ids.extend(batch_ids)

            logger.info(
                "RAG PROGRESSION document=%s chunks=%s/%s duree=%.1fs",
                document_id,
                len(nouveaux_ids),
                len(chunks),
                time.perf_counter() - debut,
            )

    except Exception:
        logger.exception(
            "RAG ERREUR document=%s, conservation des anciens chunks",
            document_id,
        )

        # Nettoyer uniquement les nouveaux chunks de cette tentative.
        # Les anciens chunks restent disponibles.
        if nouveaux_ids:
            try:
                pdf_store._collection.delete(ids=nouveaux_ids)
            except Exception:
                logger.exception(
                    "RAG nettoyage incomplet document=%s",
                    document_id,
                )

        raise

    # 5. La nouvelle version est entièrement enregistrée.
    # Supprimer uniquement les anciennes versions.
    anciens = pdf_store._collection.get(
        where={
            "$and": [
                {"usine_id": usine_id},
                {"document_id": document_id},
            ]
        },
        include=["metadatas"],
    )

    anciens_ids = [
        chunk_id
        for chunk_id, metadata in zip(
            anciens["ids"],
            anciens["metadatas"],
        )
        if metadata.get("rag_version") != version
    ]

    if anciens_ids:
        pdf_store._collection.delete(ids=anciens_ids)

    logger.info(
        "RAG TERMINE document=%s pages=%s chunks=%s duree=%.1fs",
        document_id,
        len(reader.pages),
        len(chunks),
        time.perf_counter() - debut,
    )

    return {
        "status": "indexed",
        "document_id": document_id,
        "equipment_id": equipment_id,
        "usine_id": usine_id,
        "pages": len(reader.pages),
        "chunks": len(chunks),
    }


def supprimer_pdf(document_id: int, equipment_id: int, usine_id: int):
    pdf_store._collection.delete(where={"$and": [
        {"usine_id": usine_id},
        {"equipment_id": equipment_id},
        {"document_id": document_id},
    ]})


def rechercher_pdf(
    question: str,
    usine_id: int,
    equipment_id: int | None = None,
):
    conditions = [{"usine_id": usine_id}]

    if equipment_id is not None:
        conditions.append({"equipment_id": equipment_id})

    filtre = (
        conditions[0]
        if len(conditions) == 1
        else {"$and": conditions}
    )

    documents = pdf_store.similarity_search(
        question,
        k=5,
        filter=filtre,
    )

    return documents
