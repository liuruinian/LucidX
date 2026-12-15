export interface LoginRequest {
  tenantCode: string;
  username: string;
  password: string;
}

export interface TokenResponse {
  access_token: string;
  refresh_token?: string;
  token_type: string;
  expires_in: number;
  scope?: string;
}

export interface AuthClaims {
  sub: string;
  tenant_id: number | string;
  tenant_code: string;
  isolation: string;
  permissions: string[];
  roles: string[];
  tsv: number | string;
  exp?: number;
}

export interface AuthProfile {
  userId: string;
  username: string;
  tenantId: string;
  tenantCode: string;
  isolation: string;
  permissions: string[];
  roles: string[];
  sessionVersion: number;
}
