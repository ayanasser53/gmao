import { useEffect, useState } from "react";
import { getAuthenticatedRole } from "../services/authService";
import {
  getEquipmentDocumentIndexation,
  reindexEquipmentDocument,
  type EquipmentDocumentIndexation,
} from "../services/equipmentDocumentService";

const labels: Record<string, string> = {
  NON_INDEXE: "Non indexé pour l’IA",
  EN_ATTENTE: "Indexation IA en attente",
  EN_COURS: "Indexation IA en cours",
  TERMINE: "Disponible pour l’IA",
  ERREUR: "Échec de l’indexation IA",
  INCONNU: "Indexation IA à vérifier",
  ANNULE: "Indexation IA annulée",
};

export default function EquipmentDocumentIndexStatus({ equipmentId, documentId }: {
  equipmentId: number;
  documentId: number;
}) {
  const [indexation, setIndexation] = useState<EquipmentDocumentIndexation | null>(null);
  const [error, setError] = useState("");
  const [refresh, setRefresh] = useState(0);
  const [retrying, setRetrying] = useState(false);
  const canReindex = ["SUPERADMIN", "ADMIN"].includes(getAuthenticatedRole());

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    setIndexation(null);
    async function poll() {
      try {
        const result = await getEquipmentDocumentIndexation(equipmentId, documentId);
        if (cancelled) return;
        setIndexation(result);
        setError("");
        if (["EN_ATTENTE", "EN_COURS"].includes(result.status)) {
          timer = setTimeout(() => void poll(), 3000);
        }
      } catch {
        if (cancelled) return;
        setError("État de l’indexation IA indisponible");
        timer = setTimeout(() => void poll(), 10000);
      }
    }
    void poll();
    return () => { cancelled = true; clearTimeout(timer); };
  }, [equipmentId, documentId, refresh]);

  async function retry() {
    setRetrying(true);
    try {
      await reindexEquipmentDocument(equipmentId, documentId);
      setError("");
      setRefresh(value => value + 1);
    } catch {
      setError("Impossible de relancer l’indexation IA");
    } finally {
      setRetrying(false);
    }
  }

  return (
    <span style={{ fontSize: "0.8rem" }} title={error || indexation?.error || undefined} aria-live="polite">
      {error || (indexation ? labels[indexation.status] ?? "État IA inconnu" : "Vérification de l’indexation IA…")}
      {canReindex && indexation && ["NON_INDEXE", "ERREUR", "INCONNU"].includes(indexation.status) && (
        <button type="button" onClick={() => void retry()} disabled={retrying}>
          {retrying ? "Relance…" : "Indexer pour l’IA"}
        </button>
      )}
    </span>
  );
}
