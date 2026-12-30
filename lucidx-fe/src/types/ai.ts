export interface AiSupplier {
  id: string;
  tenantId: string;
  name: string;
  baseUrl: string;
  enabled: boolean;
  keySuffix: string;
}

export interface CreateAiSupplierInput {
  name: string;
  baseUrl: string;
  apiKey: string;
}

export interface AiModel {
  id: string;
  tenantId: string;
  supplierId: string;
  modelName: string;
  modelType: string;
  contextWindow?: number | null;
  enabled: boolean;
}

export interface CreateAiModelInput {
  supplierId: string;
  modelName: string;
  modelType: string;
  contextWindow?: number | null;
}

export interface AiKnowledgeBase {
  id: string;
  tenantId: string;
  name: string;
  collectionName: string;
  enabled: boolean;
}

export interface AiAgent {
  id: string;
  tenantId: string;
  name: string;
  slug: string;
  draftRevision: number;
  publishedRevision?: number | null;
  publicUuid?: string | null;
  memoryEnabled: boolean;
  enabled: boolean;
}

export interface CreateAiAgentInput {
  name: string;
  slug: string;
  systemPrompt: string;
  memoryEnabled: boolean;
}

export interface AiAgentPublicInfo {
  uuid: string;
  name: string;
  description?: string;
  enabled: boolean;
}
