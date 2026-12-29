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

export interface AiAgentPublicInfo {
  uuid: string;
  name: string;
  description?: string;
  enabled: boolean;
}
