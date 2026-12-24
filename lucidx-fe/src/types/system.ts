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
  expireAt?: string | null;
  maxUsers?: number | null;
  usedAccounts?: number | string;
  revision?: string;
  sessionVersion: string;
  contactPerson?: string;
  contactPhone?: string;
  boundDomain?: string;
  packageId?: string | null;
  packageName?: string | null;
}

export interface FieldAccess {
  read: 'HIDDEN' | 'MASKED' | 'RAW';
  writable: boolean;
}

export type UserFieldAccess = Partial<Record<'email' | 'mobile', FieldAccess>>;

export interface User {
  id: string;
  username: string;
  tenantCode?: string;
  tenantName?: string;
  nickname?: string;
  email?: string | null;
  mobile?: string | null;
  fieldAccess?: UserFieldAccess;
  status: string;
  roleIds?: string[];
  primaryDepartmentId?: string | null;
  primaryDepartmentName?: string | null;
  postNames?: string[];
}

export interface OidcBinding {
  issuer: string;
  subject: string;
  createdAt?: string;
}

export interface OidcBindingInput {
  issuer: string;
  subject: string;
}

export interface Role {
  id: string;
  tenantCode?: string;
  tenantName?: string;
  readOnly?: boolean;
  roleCode: string;
  roleName: string;
  dataScope: string;
  protectedRole: boolean;
  status: string;
  resourceIds?: string[];
  scopeOrganizationIds?: string[];
  scopeDepartmentIds?: string[];
}

export interface UserRoles {
  userId: string;
  readOnly: boolean;
  roles: Pick<Role, 'id' | 'roleCode' | 'roleName' | 'status'>[];
}

export interface Resource {
  id: string;
  revision?: string;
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

export interface RoleGrantView {
  roleId: string;
  readOnly: boolean;
  resourceIds: string[];
  selectableIds: string[];
  tree: Resource[];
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
  expireAt?: string | null;
  maxUsers?: number | null;
  contactPerson?: string;
  contactPhone?: string;
  boundDomain?: string;
}

export type TenantUpdateInput = Pick<
  TenantCreateInput,
  'tenantName' | 'expireAt' | 'maxUsers' | 'contactPerson' | 'contactPhone' | 'boundDomain'
> & {
  id: string;
  expectedRevision?: string;
};

export interface TenantDeletion {
  tenantId: string;
  tenantCode: string;
  tenantName: string;
  revision: string;
  blockers: string[];
}

export interface ProductPackage {
  id: string;
  revision?: string;
  packageCode: string;
  packageName: string;
  remark?: string;
  resourceIds?: string[];
  menuCount: number | string;
  buttonCount: number | string;
  apiCount: number | string;
  totalResourceCount: number | string;
  tenantCount: number | string;
}

export interface ProductPackageOption {
  id: string;
  packageCode: string;
  packageName: string;
}

export interface ProductPackageImpact {
  packageId?: string | null;
  impactRevision?: string;
  addedResources: string[];
  removedResources: string[];
  addedCount: number;
  removedCount: number;
  totalResourceCount: number;
  affectedTenants: number | string;
  roleGrantsToRevoke: number | string;
  rolesAffected: number | string;
  sessionInvalidatedTenants: number | string;
  changed: boolean;
}

export interface ProductPackageCreateInput {
  packageCode: string;
  packageName: string;
  remark?: string;
  resourceIds: string[];
}

export interface ProductPackageUpdateInput {
  id: string;
  packageName: string;
  remark?: string;
  resourceIds: string[];
  expectedRevision?: string;
  expectedImpact?: ProductPackageImpact;
}

export interface PackageSubscriber {
  tenantId: string;
  tenantCode: string;
  tenantName: string;
  status: string;
}

export interface TenantPackageConfig {
  tenantId: string;
  tenantCode: string;
  tenantName: string;
  tenantType: string;
  packageId?: string | null;
  packageName?: string | null;
  packageResourceIds: string[];
  manualResourceIds: string[];
  effectiveResourceIds: string[];
}

export interface TenantPackagePreview {
  tenantId: string;
  sourcePackageId?: string | null;
  sessionVersion: string;
  packageId?: string | null;
  packageName?: string | null;
  packageResourceIds: string[];
  addedResources: string[];
  removedResources: string[];
  addedCount: number;
  removedCount: number;
  effectivePoolCount: number;
  roleGrantsToRevoke: number | string;
  rolesAffected: number | string;
  sessionInvalidated: boolean;
}

export interface UserCreateInput {
  username: string;
  password: string;
  nickname?: string;
  email?: string | null;
  mobile?: string | null;
}

export type UserUpdateInput = Pick<UserCreateInput, 'nickname' | 'email' | 'mobile'> & {
  id: string;
  status: string;
};

export interface RoleCreateInput {
  roleCode: string;
  roleName: string;
  dataScope: string;
  scopeOrganizationIds?: string[];
  scopeDepartmentIds?: string[];
}

export type RoleUpdateInput = Pick<
  RoleCreateInput,
  'roleName' | 'dataScope' | 'scopeOrganizationIds' | 'scopeDepartmentIds'
> & {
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
  expectedRevision?: string;
  status: string;
};

export interface DictType {
  id: string;
  revision?: string;
  typeCode: string;
  typeName: string;
  description?: string;
  systemFlag: boolean;
  status: 'ACTIVE' | 'DISABLED';
  itemCount: number | string;
}

export interface DictItem {
  id: string;
  revision?: string;
  typeCode: string;
  label: string;
  value: string;
  sortNo: number;
  status: 'ACTIVE' | 'DISABLED';
  remark?: string;
  systemFlag: boolean;
}

/** 兼容旧页面与测试的命名。 */
export type DictEntry = DictItem;

export interface DictTypeCreateInput {
  typeCode: string;
  typeName: string;
  description?: string;
}

export type DictTypeUpdateInput = Pick<DictTypeCreateInput, 'typeName' | 'description'> & {
  id: string;
  expectedRevision?: string;
  status: DictType['status'];
};

export interface DictItemCreateInput {
  typeCode: string;
  status?: DictItem['status'];
  label: string;
  value: string;
  sortNo: number;
  remark?: string;
}

export type DictItemUpdateInput = Pick<
  DictItemCreateInput,
  'label' | 'value' | 'sortNo' | 'remark'
> & {
  id: string;
  expectedRevision?: string;
  status: DictItem['status'];
};

export interface DictSelection {
  typeCode: string;
  expectedRevisions: Record<string, string>;
}

export interface DictImportResult {
  totalRows: number;
  successCount: number;
  updateCount: number;
  failureCount: number;
  errors: Array<{ rowNumber: number; message: string }>;
}

export interface DictPageQuery extends SystemPageQuery {
  typeCode?: string;
}
