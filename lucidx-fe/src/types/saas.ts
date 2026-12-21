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
  createdAt: string;
  readAt?: string | null;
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
