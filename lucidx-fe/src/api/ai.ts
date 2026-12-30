import { http } from './http';
import type {
  AiAgent,
  AiAgentPublicInfo,
  AiKnowledgeBase,
  AiModel,
  AiSupplier,
  CreateAiAgentInput,
  CreateAiModelInput,
  CreateAiSupplierInput,
} from '@/types/ai';

export function getAiSuppliers() {
  return http.get<unknown, AiSupplier[]>('/ai/supplier');
}

export function createAiSupplier(input: CreateAiSupplierInput) {
  return http.post<unknown, AiSupplier>('/ai/supplier', input);
}

export function updateAiSupplier(id: string, input: CreateAiSupplierInput) {
  return http.put<unknown, AiSupplier>(`/ai/supplier/${encodeURIComponent(id)}`, input);
}

export function deleteAiSupplier(id: string) {
  return http.delete<void>(`/ai/supplier/${encodeURIComponent(id)}`);
}

export function getAiModels() {
  return http.get<unknown, AiModel[]>('/ai/model');
}

export function createAiModel(input: CreateAiModelInput) {
  return http.post<unknown, AiModel>('/ai/model', input);
}

export function updateAiModel(id: string, input: CreateAiModelInput) {
  return http.put<unknown, AiModel>(`/ai/model/${encodeURIComponent(id)}`, input);
}

export function deleteAiModel(id: string) {
  return http.delete<void>(`/ai/model/${encodeURIComponent(id)}`);
}

export function getAiKnowledgeBases() {
  return http.get<unknown, AiKnowledgeBase[]>('/ai/knowledge-base');
}

export function createAiKnowledgeBase(name: string) {
  return http.post<unknown, AiKnowledgeBase>('/ai/knowledge-base', { name });
}

export function updateAiKnowledgeBase(id: string, name: string) {
  return http.put<unknown, AiKnowledgeBase>(`/ai/knowledge-base/${encodeURIComponent(id)}`, { name });
}

export function deleteAiKnowledgeBase(id: string) {
  return http.delete<void>(`/ai/knowledge-base/${encodeURIComponent(id)}`);
}

export function ingestAiKnowledgeText(
  id: string,
  input: { fileName: string; contentType: string; content: string },
) {
  return http.post<unknown, string>(`/ai/knowledge-base/${encodeURIComponent(id)}/documents`, input);
}

export function getAiAgents() {
  return http.get<unknown, AiAgent[]>('/ai/agent');
}

export function createAiAgent(input: CreateAiAgentInput) {
  return http.post<unknown, AiAgent>('/ai/agent', input);
}

export function updateAiAgent(id: string, input: CreateAiAgentInput) {
  return http.put<unknown, AiAgent>(`/ai/agent/${encodeURIComponent(id)}`, input);
}

export function deleteAiAgent(id: string) {
  return http.delete<void>(`/ai/agent/${encodeURIComponent(id)}`);
}

export function publishAiAgent(id: string) {
  return http.post<unknown, AiAgent>(`/ai/agent/${encodeURIComponent(id)}/publish`);
}

export async function getPublicAgent(uuid: string): Promise<AiAgentPublicInfo> {
  const response = await fetch(`/ai-public/agent/${encodeURIComponent(uuid)}`, {
    credentials: 'omit',
    headers: { Accept: 'application/json' },
  });
  if (!response.ok) throw new Error('公开 Agent 暂不可用');
  return (await response.json()) as AiAgentPublicInfo;
}
