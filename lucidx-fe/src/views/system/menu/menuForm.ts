import type { Resource, ResourceCreateInput, ResourceUpdateInput } from '@/types/system';
import { ROOT_PARENT_ID } from './menuTree';

export type ResourceFormMode = 'create' | 'edit';

export interface ResourceFormState {
  parentId: string;
  resourceType: Resource['resourceType'];
  scope: Resource['scope'];
  resourceCode: string;
  resourceName: string;
  perms: string;
  routePath: string;
  component: string;
  icon: string;
  sortNo: number | null;
  visible: boolean;
  httpMethod: string;
  apiPattern: string;
  status: string;
}

export type ResourceFormField = keyof ResourceFormState;
export type ResourceFormErrors = Partial<Record<ResourceFormField, string>>;

const RESOURCE_CODE_PATTERN = /^[a-z][a-z0-9:_-]{1,127}$/;

export function emptyResourceForm(overrides: Partial<ResourceFormState> = {}): ResourceFormState {
  return {
    parentId: ROOT_PARENT_ID,
    resourceType: 'DIR',
    scope: 'T',
    resourceCode: '',
    resourceName: '',
    perms: '',
    routePath: '',
    component: '',
    icon: '',
    sortNo: 0,
    visible: true,
    httpMethod: '',
    apiPattern: '',
    status: 'ACTIVE',
    ...overrides,
  };
}

export function formFromResource(resource: Resource): ResourceFormState {
  return {
    parentId: resource.parentId ?? ROOT_PARENT_ID,
    resourceType: resource.resourceType,
    scope: resource.scope,
    resourceCode: resource.resourceCode,
    resourceName: resource.resourceName,
    perms: resource.perms ?? '',
    routePath: resource.routePath ?? '',
    component: resource.component ?? '',
    icon: resource.icon ?? '',
    sortNo: resource.sortNo ?? 0,
    visible: resource.visible ?? true,
    httpMethod: resource.httpMethod ?? '',
    apiPattern: resource.apiPattern ?? '',
    status: resource.status,
  };
}

/** 新建时切换类型：保留仍适用的值，清空新类型不使用的隐藏字段 */
export function applyResourceType(form: ResourceFormState, nextType: Resource['resourceType']) {
  const keepsPerms = nextType === 'MENU' || nextType === 'BUTTON' || nextType === 'API';
  const keepsRoute = nextType === 'DIR' || nextType === 'MENU';
  const keepsIcon = nextType === 'DIR' || nextType === 'MENU';

  return {
    ...form,
    resourceType: nextType,
    perms: keepsPerms ? form.perms : '',
    routePath: keepsRoute ? form.routePath : '',
    component: nextType === 'MENU' ? form.component : '',
    icon: keepsIcon ? form.icon : '',
    httpMethod: nextType === 'API' ? form.httpMethod : '',
    apiPattern: nextType === 'API' ? form.apiPattern : '',
    visible: keepsRoute ? form.visible : true,
  };
}

export function validateResourceForm(
  form: ResourceFormState,
  mode: ResourceFormMode,
): ResourceFormErrors {
  const errors: ResourceFormErrors = {};
  const type = form.resourceType;

  if (mode === 'create') {
    if (!form.parentId) {
      errors.parentId = '请选择父节点';
    }
    if (!form.scope) {
      errors.scope = '请选择资源范围';
    }
    const code = form.resourceCode.trim();
    if (!code) {
      errors.resourceCode = '请输入资源编码';
    } else if (!RESOURCE_CODE_PATTERN.test(code)) {
      errors.resourceCode = '小写字母开头，仅含小写字母/数字/冒号/下划线/中划线，长度 2~128';
    }
  }

  const name = form.resourceName.trim();
  if (!name) {
    errors.resourceName = '请输入资源名称';
  } else if (name.length > 128) {
    errors.resourceName = '资源名称不超过 128 字符';
  }

  if (type === 'MENU' || type === 'BUTTON' || type === 'API') {
    const perms = form.perms.trim();
    if ((type === 'BUTTON' || type === 'API') && !perms) {
      errors.perms = '请输入权限标识';
    } else if (perms.length > 128) {
      errors.perms = '权限标识不超过 128 字符';
    }
  }

  if (type === 'DIR' || type === 'MENU') {
    const routePath = form.routePath.trim();
    if (type === 'MENU' && !routePath) {
      errors.routePath = '请输入路由路径';
    } else if (routePath && !routePath.startsWith('/')) {
      errors.routePath = '路由路径需以 / 开头';
    }
  }

  if (type === 'MENU' && !form.component.trim()) {
    errors.component = '请输入组件路径';
  }

  if (type === 'API') {
    if (!form.httpMethod.trim()) {
      errors.httpMethod = '请选择 HTTP 方法';
    }
    const apiPattern = form.apiPattern.trim();
    if (!apiPattern) {
      errors.apiPattern = '请输入 API 路径';
    } else if (!apiPattern.startsWith('/')) {
      errors.apiPattern = 'API 路径需以 / 开头';
    }
  }

  if (form.sortNo == null || !Number.isInteger(form.sortNo) || form.sortNo < 0) {
    errors.sortNo = '排序需为不小于 0 的整数';
  }

  if (mode === 'edit' && form.status !== 'ACTIVE' && form.status !== 'DISABLED') {
    errors.status = '请选择状态';
  }

  return errors;
}

export function hasFormErrors(errors: ResourceFormErrors): boolean {
  return Object.keys(errors).length > 0;
}

export function toCreateResourceInput(form: ResourceFormState): ResourceCreateInput {
  const base: ResourceCreateInput = {
    parentId: form.parentId,
    resourceType: form.resourceType,
    scope: form.scope,
    resourceCode: form.resourceCode.trim(),
    resourceName: form.resourceName.trim(),
    sortNo: form.sortNo ?? 0,
    visible: form.visible,
  };

  switch (form.resourceType) {
    case 'DIR':
      return {
        ...base,
        routePath: optionalText(form.routePath),
        icon: optionalText(form.icon),
      };
    case 'MENU':
      return {
        ...base,
        perms: optionalText(form.perms),
        routePath: optionalText(form.routePath),
        component: optionalText(form.component),
        icon: optionalText(form.icon),
      };
    case 'BUTTON':
      return {
        ...base,
        perms: optionalText(form.perms),
      };
    case 'API':
      return {
        ...base,
        perms: optionalText(form.perms),
        httpMethod: optionalText(form.httpMethod),
        apiPattern: optionalText(form.apiPattern),
      };
  }
}

export function toUpdateResourceInput(id: string, form: ResourceFormState): ResourceUpdateInput {
  const base = {
    id,
    resourceName: form.resourceName.trim(),
    sortNo: form.sortNo ?? 0,
    visible: form.visible,
    status: form.status,
  };

  switch (form.resourceType) {
    case 'DIR':
      return {
        ...base,
        routePath: optionalText(form.routePath),
        icon: optionalText(form.icon),
      };
    case 'MENU':
      return {
        ...base,
        perms: optionalText(form.perms),
        routePath: optionalText(form.routePath),
        component: optionalText(form.component),
        icon: optionalText(form.icon),
      };
    case 'BUTTON':
      return {
        ...base,
        perms: optionalText(form.perms),
      };
    case 'API':
      return {
        ...base,
        perms: optionalText(form.perms),
        httpMethod: optionalText(form.httpMethod),
        apiPattern: optionalText(form.apiPattern),
      };
  }
}

function optionalText(value: string): string | undefined {
  const trimmed = value.trim();
  return trimmed ? trimmed : undefined;
}
