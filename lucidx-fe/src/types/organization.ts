export interface Organization {
  id: string;
  organizationCode: string;
  organizationName: string;
  sortNo: number;
  status: string;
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
}

export interface Post {
  id: string;
  organizationId: string;
  postCode: string;
  postName: string;
  sortNo: number;
  status: string;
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

export type OrganizationCreateInput = Omit<Organization, 'id' | 'status'>;
export type OrganizationUpdateInput = Omit<Organization, 'organizationCode'>;
export type DepartmentCreateInput = Omit<Department, 'id' | 'status' | 'children'>;
export type DepartmentUpdateInput = Omit<
  Department,
  'organizationId' | 'departmentCode' | 'children'
>;
export type PostCreateInput = Omit<Post, 'id' | 'status'>;
export type PostUpdateInput = Omit<Post, 'organizationId' | 'postCode'>;
