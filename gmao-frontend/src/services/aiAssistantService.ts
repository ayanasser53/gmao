
import api from "./api";

export interface AiPdfSource {
  document_id: number;
  equipment_id: number;
  source: string;
  page: number;
}

export interface AiInterventionSource {
  activity_id?: number;
  equipment_code?: string;
  task_status?: string;
}

export interface AiDiagnosticResponse {
  question: string;
  answer: string;
  model: string;
  sources_pdf: AiPdfSource[];
  sources_interventions: AiInterventionSource[];
}

export async function askAiDiagnostic(
  equipmentId: number,
  question: string,
): Promise<AiDiagnosticResponse> {
  const response = await api.post<AiDiagnosticResponse>(
    `/equipment/${equipmentId}/diagnostic`,
    {
      question,
    },
    {
      timeout: 360000,
    },
  );

  return response.data;
}

export interface AiChatResponse {
  question: string;
  answer: string;
  model: string;
}

export async function askAiChat(
  question: string
): Promise<AiChatResponse> {
  const response = await api.post<AiChatResponse>(
    "/ai/chat",
    { question },
    { timeout: 360000 }
  );

  return response.data;
}
