"""Recherche des sources pour le diagnostic SmartMaint.

Ce module n'indexe aucun document et ne modifie pas ChromaDB.
La vérification des autorisations est effectuée par Spring Boot avant l'appel.
"""
from app.equipment_pdf_rag import rechercher_pdf
from app.rag_service import interventions_store


def rechercher_sources_diagnostic(question: str, usine_id: int, equipment_id: int, equipment_code: str):
    """Retourne les extraits PDF et interventions du même équipement.

    Le code équipement doit être résolu côté Spring Boot à partir de l'ID
    et de l'usine autorisés, jamais accepté directement depuis React.
    """
    pdf = rechercher_pdf(question=question, usine_id=usine_id, equipment_id=equipment_id)
    historique = interventions_store.similarity_search(
        question,
        k=8,
        filter={"$and": [{"usine_id": usine_id}, {"equipment": equipment_code}]},
    )
    historique = [
        doc for doc in historique
        if str(doc.metadata.get("task_status", "")).upper() != "CANCELED"
        and "Statut activite : CANCELED" not in doc.page_content
    ][:5]
    return pdf, historique
