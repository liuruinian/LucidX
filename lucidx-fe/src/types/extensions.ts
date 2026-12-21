export interface WorkflowDesign {
  name: string;
  steps: { name: string; reviewerId: string }[];
}

export interface WorkflowWorkspace {
  designs: { id: string; name: string; stepCount: number }[];
  mine: { id: string; title: string; state: 'PENDING' | 'APPROVED' | 'REJECTED' }[];
}

export interface ReviewTask {
  id: string;
  node: string;
  title: string;
}

export type ReportFormat = 'XLSX' | 'DOCX' | 'PDF';

export interface LedgerEntry {
  reference: string;
  bookedOn: string;
  amount: string;
  category: string;
  email?: string;
}

export interface ReportColumn {
  field: keyof LedgerEntry;
  label: string;
}

export interface ReportDefinition {
  title: string;
  columns: ReportColumn[];
}

export interface ReportPeriod {
  from?: string;
  to?: string;
}

export interface ReportPreview {
  title: string;
  headers: string[];
  rows: string[][];
}

export interface ReportSummary {
  id: string;
  title: string;
}

export interface PublishedRule {
  id: string;
  name: string;
  source: string;
}

export interface RuleOutcome {
  result: string;
  path: string[];
}

export type RuleInputs = Record<'amount' | 'quantity' | 'score', string>;

export type ReceiptChannel = 'IN_APP' | 'WEBHOOK' | 'SMTP' | 'SMS' | 'ARCHIVE';

export interface IntegrationGrant {
  keyId: string;
  label: string;
  channel: ReceiptChannel;
}

export interface IntegrationCatalog {
  grants: (IntegrationGrant & { id: string })[];
  channels: ReceiptChannel[];
}
