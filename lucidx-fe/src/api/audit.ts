import type { AuditFilterParams, AuditPageParams, AuditWindow } from '@/types/audit';
import { http } from './http';

function filterParams(query: AuditPageParams): AuditFilterParams {
  return {
    tenantId: query.tenantId,
    operation: query.operation,
    source: query.source,
    outcome: query.outcome,
    from: query.from,
    to: query.to,
  };
}

export function getAuditPage(query: AuditPageParams): Promise<AuditWindow> {
  return http.get<AuditWindow, AuditWindow>('/system/audit/page', {
    params: {
      mode: 'cursor',
      cursor: query.cursor,
      pageSize: query.pageSize,
      ...filterParams(query),
    },
  });
}

export async function exportAudits(query: AuditPageParams): Promise<Blob> {
  const filters = filterParams(query);
  let result: Blob;
  try {
    result = (await http.get('/system/audit/export', {
      params: filters,
      responseType: 'blob',
    })) as unknown as Blob;
  } catch (cause) {
    throw new Error(await exportErrorMessage(cause));
  }
  if (result.type.includes('json')) {
    const payload = JSON.parse(await result.text()) as { msg?: string };
    throw new Error(payload.msg ?? '审计导出失败，请缩小筛选范围后重试');
  }
  return result;
}

async function exportErrorMessage(cause: unknown) {
  const data = (cause as { response?: { data?: unknown } })?.response?.data;
  if (data instanceof Blob && data.type.includes('json')) {
    try {
      const payload = JSON.parse(await data.text()) as { msg?: string };
      if (payload.msg) {
        return payload.msg;
      }
    } catch {
      // 无法解析的错误响应使用统一提示。
    }
  }
  if (cause instanceof Error && !('response' in cause) && cause.message) {
    return cause.message;
  }
  return '审计导出失败，请检查导出权限或缩小筛选范围后重试';
}
