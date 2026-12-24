export interface Organization {
  id: string;
  organizationCode: string;
  organizationName: string;
  sortNo: number;
  status: string;
  revision?: string;
}

export interface Department {
  id: string;
  organizationId: string;
  parentId: string;
  departmentCode: string;
  departmentName: string;
  sortNo: number;
  status: string;
  children: Department[];
  revision?: string;
}

export interface Post {
  id: string;
  organizationId: string;
  postCode: string;
  postName: string;
  sortNo: number;
  status: string;
  revision?: string;
}

export interface OrganizationDirectory {
  organizations: Organization[];
  departments: Department[];
  posts: Post[];
}

export interface UserMembership {
  primaryDepartmentId: string | null;
  departmentIds: string[];
  postIds: string[];
}

export type OrganizationCreateInput = Omit<Organization, 'id' | 'status' | 'revision'>;
export type OrganizationUpdateInput = Omit<Organization, 'organizationCode' | 'revision'> & {
  expectedRevision?: string;
};
export type DepartmentCreateInput = Omit<Department, 'id' | 'status' | 'children' | 'revision'>;
export type DepartmentUpdateInput = Omit<
  Department,
  'organizationId' | 'departmentCode' | 'children' | 'revision'
> & { expectedRevision?: string };
export type PostCreateInput = Omit<Post, 'id' | 'status' | 'revision'>;
export type PostUpdateInput = Omit<Post, 'organizationId' | 'postCode' | 'revision'> & {
  expectedRevision?: string;
};
