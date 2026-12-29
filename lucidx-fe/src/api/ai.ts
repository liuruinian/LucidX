import { http } from './http';
import type { AiAgentPublicInfo, AiSupplier, CreateAiSupplierInput } from '@/types/ai';

export function getAiSuppliers() {
  return http.get<unknown, AiSupplier[]>('/ai/supplier');
}

export function createAiSupplier(input: CreateAiSupplierInput) {
  return http.post<unknown, AiSupplier>('/ai/supplier', input);
}

export async function getPublicAgent(uuid: string): Promise<AiAgentPublicInfo> {
  const response = await fetch(`/ai-public/agent/${encodeURIComponent(uuid)}`, {
    credentials: 'omit',
    headers: { Accept: 'application/json' },
  });
  if (!response.ok) throw new Error('公开 Agent 暂不可用');
  return (await response.json()) as AiAgentPublicInfo;
}
