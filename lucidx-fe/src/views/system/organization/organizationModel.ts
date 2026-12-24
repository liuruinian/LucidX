export type DirectoryKind = 'organization' | 'department' | 'post';

export interface DirectoryRow {
  id: string;
  code: string;
  name: string;
  organizationId?: string;
  parentId?: string;
  sortNo: number;
  status: string;
  revision?: string;
  depth?: number;
  hasChildren?: boolean;
}

export const directoryLabels: Record<DirectoryKind, string> = {
  organization: '组织',
  department: '部门',
  post: '岗位',
};
