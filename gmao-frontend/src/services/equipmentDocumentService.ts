
import api from "./api";

export interface EquipmentDocumentResponse {
  id: number;
  name: string;
  type: string;
  size: number;
  indexStatus: string;
  indexError: string | null;
}

export interface EquipmentDocumentIndexation {
  jobId: string | null;
  status: string;
  error: string | null;
}

export async function getEquipmentDocumentIndexation(equipmentId: number, documentId: number) {
  const response = await api.get<EquipmentDocumentIndexation>(
    `${documentUrl(equipmentId)}/${documentId}/indexation`,
  );
  return response.data;
}

export async function reindexEquipmentDocument(equipmentId: number, documentId: number) {
  await api.post(`${documentUrl(equipmentId)}/${documentId}/reindex`);
}

const documentUrl = (equipmentId: number) =>
  `/equipment/${equipmentId}/documents`;

// 1. Récupérer les documents d'un équipement
export async function getEquipmentDocuments(
  equipmentId: number
): Promise<EquipmentDocumentResponse[]> {
  const response = await api.get<EquipmentDocumentResponse[]>(
    documentUrl(equipmentId)
  );

  return response.data;
}

// 2. Envoyer un PDF vers Spring Boot / MySQL
export async function uploadEquipmentDocument(
  equipmentId: number,
  file: File
): Promise<EquipmentDocumentResponse> {
  const formData = new FormData();
  formData.append("file", file);

  const response = await api.post<EquipmentDocumentResponse>(
    documentUrl(equipmentId),
    formData,
    { timeout: 120000 }
  );

  return response.data;
}

// 3. Télécharger un PDF depuis MySQL
export async function downloadEquipmentDocument(
  equipmentId: number,
  documentId: number
): Promise<Blob> {
  const response = await api.get<Blob>(
    `${documentUrl(equipmentId)}/${documentId}`,
    {
      responseType: "blob",
      timeout: 120000,
    }
  );

  return response.data;
}

// 4. Supprimer un PDF de MySQL
export async function deleteEquipmentDocument(
  equipmentId: number,
  documentId: number
): Promise<void> {
  await api.delete(
    `${documentUrl(equipmentId)}/${documentId}`
  );
}
