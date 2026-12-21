export type AuditSource = 'SYSTEM' | 'AUTH' | 'BFF';

export type AuditActorKind = 'USER' | 'SERVICE' | 'UNKNOWN';

export type AuditOutcome = 'SUCCESS' | 'FAILURE';

export interface AuditRecord {
  eventId: string;
  source: AuditSource;
  tenantId: string | number | null;
  actorKind: AuditActorKind;
  actorId: string | null;
  actingBy: string | null;
  operation: string;
  targetType: string;
  targetId: string | null;
  outcome: AuditOutcome;
  occurredAt: string;
  receivedAt: string;
  traceId: string | null;
  metadata: Record<string, string>;
}

export interface AuditFilterParams {
  tenantId?: number | string;
  operation?: string;
  source?: AuditSource;
  outcome?: AuditOutcome;
  from?: string;
  to?: string;
}

export interface AuditPageParams extends AuditFilterParams {
  pageNum: number;
  pageSize: number;
  cursor?: string;
}

export interface AuditWindow {
  records: AuditRecord[];
  nextCursor: string | null;
}
