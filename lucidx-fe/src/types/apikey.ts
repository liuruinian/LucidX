import type { LxTableQuery } from './table';

export interface UpstreamNode {
  host: string;
  port: number;
  weight: number;
}

export interface ApiKeyItem {
  id: string;
  tenantId?: string;
  tenantCode?: string;
  customerCode: string;
  customerName: string;
  customerType?: string;
  contactPerson?: string;
  contactPhone?: string;
  contactEmail?: string;
  region?: string;
  appKey: string;
  userId?: string;
  bindUsername?: string;
  bindNickname?: string;
  bindStatus: number;
  bindTime?: string;
  unbindTime?: string;
  bindBy?: string;
  status: number;
  syncStatus: string;
  syncMessage?: string;
  lastSyncAt?: string;
  remark?: string;
  extJson?: string;
  authorizedRouteCount: number;
  version: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface ApiKeyPageQuery extends LxTableQuery {
  keyword?: string;
  status?: number | '';
  bindStatus?: number | '';
}

export interface ApiKeyCreateInput {
  customerCode: string;
  customerName: string;
  customerType?: string;
  contactPerson?: string;
  contactPhone?: string;
  contactEmail?: string;
  region?: string;
  remark?: string;
  extJson?: string;
}

export interface ApiKeyUpdateInput extends Omit<ApiKeyCreateInput, 'customerCode'> {
  id: string;
  expectedVersion?: string;
}

export interface ApiKeySecretResult {
  id: string;
  appKey: string;
  secret: string;
  message?: string;
}

export interface ApiKeyCredential {
  id: string;
  appKey: string;
  consumerUsername: string;
  credentialId: string;
  credentialKeyId: string;
  status: number;
  bindStatus: number;
  userId?: string;
  bindUsername?: string;
  bindNickname?: string;
  syncStatus: string;
  syncMessage?: string;
  lastSyncAt?: string;
}

export interface OpenApiRoute {
  id: string;
  routeKey: string;
  routeName: string;
  module?: string;
  httpMethod: string;
  uri: string;
  hosts: string[];
  upstreamNodes: UpstreamNode[];
  hostHeader?: string;
  aclEnabled: boolean;
  status: 'ACTIVE' | 'DISABLED';
  remark?: string;
  syncStatus: string;
  syncMessage?: string;
  lastSyncAt?: string;
  version: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface OpenApiRouteCreateInput {
  routeKey: string;
  routeName: string;
  module?: string;
  httpMethod: string;
  uri: string;
  hosts: string[];
  upstreamNodes: UpstreamNode[];
  hostHeader?: string;
  aclEnabled: boolean;
  remark?: string;
}

export interface OpenApiRouteUpdateInput extends OpenApiRouteCreateInput {
  id: string;
  expectedVersion?: string;
}

export interface ApiKeyAuthorization {
  bindId: string;
  authorizedRouteIds: string[];
  routes: OpenApiRoute[];
}

export interface ApiKeySyncResult {
  id: string;
  appKey: string;
  syncStatus: string;
  syncMessage?: string;
  lastSyncAt?: string;
  effectiveRoutes: string[];
}

export interface RouteSyncError {
  routeKey: string;
  message: string;
}

export interface OpenApiRouteSyncResult {
  total: number;
  createdCount: number;
  updatedCount: number;
  disabledCount: number;
  deletedCount: number;
  failedCount: number;
  cleanup: boolean;
  syncedAt?: string;
  errors: RouteSyncError[];
}

export interface BindUserOption {
  id: string;
  username: string;
  nickname?: string;
}

export interface ApiKeyDebugResult {
  status: number;
  elapsedMs: number;
  headers: Record<string, string[]>;
  body: string;
}

export interface ApiKeyDebugInput {
  method: string;
  path: string;
  headers: Record<string, string>;
  body?: string;
}
