import type {
  IntegrationCatalog,
  IntegrationGrant,
  LedgerEntry,
  PublishedRule,
  ReportDefinition,
  ReportFormat,
  ReportPeriod,
  ReportPreview,
  ReportSummary,
  ReviewTask,
  RuleInputs,
  RuleOutcome,
  WorkflowDesign,
  WorkflowWorkspace,
} from '@/types/extensions';

import { attachment, requireId, spreadsheetMime } from './attachment';
import { http } from './http';

const reportTypes: Record<ReportFormat, string> = {
  XLSX: spreadsheetMime,
  DOCX: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  PDF: 'application/pdf',
};

export function loadWorkflows() {
  return http.get<unknown, WorkflowWorkspace>('/system/workflow');
}

export function publishWorkflow(design: WorkflowDesign) {
  return http.post<unknown, string>('/system/workflow', design);
}

export async function loadDiagram(id: string) {
  return http.get<unknown, string>(`/system/workflow/${requireId(id)}/bpmn`);
}

export async function startWorkflow(id: string, title: string) {
  return http.post<unknown, string>(`/system/workflow/${requireId(id)}/start`, { title });
}

export function loadTasks() {
  return http.get<unknown, ReviewTask[]>('/system/workflow/tasks');
}

export async function approveTask(id: string, approve: boolean) {
  if (!/^[a-zA-Z0-9-]{1,64}$/.test(id)) {
    throw new Error('任务编号无效');
  }

  return http.post<unknown, string>(`/system/workflow/tasks/${id}`, { approve });
}

export function loadReports() {
  return http.get<unknown, ReportSummary[]>('/system/report');
}

export function publishReport(definition: ReportDefinition) {
  return http.post<unknown, string>('/system/report', definition);
}

export function recordEntry(entry: LedgerEntry) {
  return http.post<unknown, string>('/system/report/entries', entry);
}

export async function previewReport(id: string, period: ReportPeriod) {
  return http.get<unknown, ReportPreview>(`/system/report/${requireId(id)}/preview`, {
    params: period,
  });
}

export async function downloadReport(id: string, format: ReportFormat, period: ReportPeriod) {
  return attachment(`/system/report/${requireId(id)}/export`, reportTypes[format], {
    ...period,
    format,
  });
}

export function loadRules() {
  return http.get<unknown, PublishedRule[]>('/system/rule');
}

export function publishRule(name: string, source: string) {
  return http.post<unknown, string>('/system/rule', { name, source });
}

export function trialRule(source: string, inputs: RuleInputs) {
  return http.post<unknown, RuleOutcome>('/system/rule/trial', { source, inputs });
}

export async function evaluateRule(id: string, inputs: RuleInputs) {
  return http.post<unknown, RuleOutcome>(`/system/rule/${requireId(id)}/evaluate`, { inputs });
}

export function loadIntegrations() {
  return http.get<unknown, IntegrationCatalog>('/system/integration');
}

export function connectIntegration(grant: IntegrationGrant) {
  return http.post<unknown, string>('/system/integration', grant);
}

export async function revokeIntegration(id: string) {
  return http.delete<unknown, void>(`/system/integration/${requireId(id)}`);
}
