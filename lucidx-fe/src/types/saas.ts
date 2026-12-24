export type SheetFormat = 'CSV' | 'XLSX';

export interface ImportReport {
  inserted: number;
  errors: { row: number; message: string }[];
}

export interface StoredFile {
  id: string;
  fileName: string;
  mediaType: string;
  byteSize: string;
  sha256: string;
}

export interface InboxMessage {
  id: string;
  subject: string;
  body: string;
  notificationType: string;
  createdAt: string;
  readAt?: string | null;
}

export interface NotificationChannelStatus {
  channel: 'IN_APP' | 'SMTP' | 'WEBHOOK';
  ready: number;
  sending: number;
  delivered: number;
  dead: number;
  lastDeliveredAt?: string | null;
}

export interface InboxSummary {
  unreadCount: number;
  availableTypes: string[];
  channelStatuses: NotificationChannelStatus[];
}

export interface NotificationPreference {
  channel: NotificationChannelStatus['channel'];
  notificationType: string;
  enabled: boolean;
}

export interface DeveloperCredentials {
  appKey: string;
  secret: string;
}

export interface DeveloperProfile {
  tenantId: string;
  tenantCode: string;
  appKey: string;
  customerCode: string;
  customerName: string;
  userId: string;
  username: string;
  nickname: string;
  status: number;
  syncStatus: string;
  lastSyncAt?: string | null;
}

export interface DeveloperRoute {
  routeKey: string;
  routeName: string;
  module: string;
  httpMethod: string;
  uri: string;
  aclEnabled: boolean;
  status: string;
  syncStatus: string;
}

export interface DeveloperVerifyInput {
  method: string;
  path: string;
}

export interface DeveloperVerifyResult {
  routeKey: string;
  status: number;
  elapsedMs: number;
  headers: Record<string, string[]>;
  body: string;
  curl: string;
}

export interface ProvisionTenantInput {
  tenantCode: string;
  tenantName: string;
  packageId: string;
  organizationName: string;
  username: string;
  password: string;
}

export interface ProvisionedTenant {
  tenantId: string;
  organizationId: string;
  departmentId: string;
  administratorId: string;
  roleId: string;
  packageId: string;
}
