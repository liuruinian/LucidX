export type NavResourceType = 'DIR' | 'MENU' | 'BUTTON' | 'API';

export interface NavNode {
  id: string;
  parentId?: string | null;
  resourceType: NavResourceType;
  resourceCode: string;
  resourceName: string;
  routePath?: string;
  component?: string;
  icon?: string;
  sortNo?: number;
  visible?: boolean;
  perms?: string;
  children?: NavNode[];
}
