import axios from 'axios';
import { createApisixHmacHeaders } from '@/shared/apiKeySign';
import type {
  DeveloperCredentials,
  DeveloperProfile,
  DeveloperRoute,
  DeveloperVerifyInput,
  DeveloperVerifyResult,
} from '@/types/saas';

interface Envelope<T> {
  code: number;
  msg: string;
  data?: T;
}

const developerHttp = axios.create({
  baseURL: import.meta.env.VITE_DEVELOPER_PORTAL_BASE_URL || '',
  timeout: 15_000,
  withCredentials: false,
});

async function headers(credentials: DeveloperCredentials, method: 'GET' | 'POST', path: string) {
  const signed = await createApisixHmacHeaders({
    appKey: credentials.appKey,
    secret: credentials.secret,
    method,
    path,
  });
  return { 'X-Lx-Date': signed.Date, Authorization: signed.Authorization };
}

function unwrap<T>(envelope: Envelope<T>): T {
  if (envelope.code !== 0 || envelope.data === undefined) {
    throw new Error(envelope.msg || '开发者门户请求失败');
  }
  return envelope.data;
}

export async function getDeveloperProfile(
  credentials: DeveloperCredentials,
): Promise<DeveloperProfile> {
  const path = '/openapi/developer/profile';
  const response = await developerHttp.get<Envelope<DeveloperProfile>>(path, {
    headers: await headers(credentials, 'GET', path),
  });
  return unwrap(response.data);
}

export async function getDeveloperRoutes(
  credentials: DeveloperCredentials,
): Promise<DeveloperRoute[]> {
  const path = '/openapi/developer/routes';
  const response = await developerHttp.get<Envelope<DeveloperRoute[]>>(path, {
    headers: await headers(credentials, 'GET', path),
  });
  return unwrap(response.data);
}

export async function verifyDeveloperRoute(
  credentials: DeveloperCredentials,
  input: DeveloperVerifyInput,
): Promise<DeveloperVerifyResult> {
  const path = '/openapi/developer/verify';
  const response = await developerHttp.post<Envelope<DeveloperVerifyResult>>(path, input, {
    headers: await headers(credentials, 'POST', path),
  });
  return unwrap(response.data);
}
