export interface LoginRequest {
  tenantCode: string;
  username: string;
  password: string;
  rememberIdentity?: boolean;
}

export interface CsrfResponse {
  csrfToken: string;
}

export interface AuthProfile {
  userId: string;
  username: string;
  tenantId: string;
  tenantCode: string;
  isolation: string;
  permissions: string[];
  roles: string[];
  sessionVersion: string | number;
}

export interface SessionResponse {
  profile: AuthProfile;
  csrfToken: string;
  expiresIn: string | number;
}
