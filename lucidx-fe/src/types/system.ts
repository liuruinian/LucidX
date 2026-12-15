import type { LxTableQuery } from './table';

export interface Tenant {
  id: string;
  tenantCode: string;
  tenantName: string;
  tenantType: string;
  isolationMode: string;
  schemaName?: string;
  dsKey?: string;
  status: string;
  expireAt?: string;
  maxUsers?: number;
  sessionVersion: string;
}

export interface User {
  id: string;
  username: string;
  nickname?: string;
  email?: string;
  mobile?: string;
  status: string;
  roleIds?: string[];
}

export interface Role {
  id: string;
  roleCode: string;
  roleName: string;
  dataScope: string;
  protectedRole: boolean;
  status: string;
  resourceIds?: string[];
}

export interface Resource {
  id: string;
  parentId?: string;
  resourceType: 'DIR' | 'MENU' | 'BUTTON' | 'API';
  scope: 'P' | 'T';
  resourceCode: string;
  resourceName: string;
  perms?: string;
  routePath?: string;
  component?: string;
  icon?: string;
  sortNo?: number;
  visible?: boolean;
  httpMethod?: string;
  apiPattern?: string;
  status: string;
  children?: Resource[];
}

export interface RoleDiff {
  added: string[];
  removed: string[];
  total: number;
}

export interface SystemPageQuery extends LxTableQuery {
  keyword?: string;
  status?: string;
}

export interface TenantCreateInput {
  tenantCode: string;
  tenantName: string;
  tenantType: string;
  isolationMode: string;
  schemaName?: string;
  dsKey?: string;
  expireAt?: string;
  maxUsers?: number;
}

export type TenantUpdateInput = Pick<TenantCreateInput, 'tenantName' | 'expireAt' | 'maxUsers'> & {
  id: string;
};

export interface UserCreateInput {
  username: string;
  password: string;
  nickname?: string;
  email?: string;
  mobile?: string;
}

export type UserUpdateInput = Pick<UserCreateInput, 'nickname' | 'email' | 'mobile'> & {
  id: string;
  status: string;
};

export interface RoleCreateInput {
  roleCode: string;
  roleName: string;
  dataScope: string;
}

export type RoleUpdateInput = Pick<RoleCreateInput, 'roleName' | 'dataScope'> & {
  id: string;
  status: string;
};

export interface ResourceCreateInput {
  parentId: string;
  resourceType: Resource['resourceType'];
  scope: Resource['scope'];
  resourceCode: string;
  resourceName: string;
  perms?: string;
  routePath?: string;
  component?: string;
  icon?: string;
  sortNo?: number;
  visible: boolean;
  httpMethod?: string;
  apiPattern?: string;
}

export type ResourceUpdateInput = Pick<
  ResourceCreateInput,
  | 'resourceName'
  | 'perms'
  | 'routePath'
  | 'component'
  | 'icon'
  | 'sortNo'
  | 'visible'
  | 'httpMethod'
  | 'apiPattern'
> & {
  id: string;
  status: string;
};

export interface DictEntry {
  id: string;
  type: string;
  label: string;
  value: string;
  sortNo: number;
  status: 'ACTIVE' | 'DISABLED';
  remark?: string;
}
