import { describe, expect, it } from 'vitest';
import type { Resource } from '@/types/system';
import {
  applyResourceType,
  emptyResourceForm,
  formFromResource,
  toCreateResourceInput,
  toUpdateResourceInput,
  validateResourceForm,
} from './menuForm';

describe('menuForm helpers', () => {
  it('accepts an empty menu destination only for a hidden permission group', () => {
    const group = emptyResourceForm({
      resourceName: '交付权限',
      resourceType: 'MENU',
      visible: false,
    });
    expect(validateResourceForm(group, 'edit')).toEqual({});
    expect(validateResourceForm({ ...group, visible: true }, 'edit')).toMatchObject({
      routePath: expect.any(String),
      component: expect.any(String),
    });
    expect(
      validateResourceForm({ ...group, routePath: '/delivery' }, 'edit').component,
    ).toBeTruthy();
    expect(
      validateResourceForm({ ...group, component: 'system/delivery' }, 'edit').routePath,
    ).toBeTruthy();
  });

  it('rejects invalid or oversized targets and sorting outside the server contract', () => {
    const menu = emptyResourceForm({
      resourceName: '报表',
      resourceType: 'MENU',
      routePath: '/report',
      component: 'system/report/index',
    });
    expect(
      validateResourceForm({ ...menu, routePath: '//invalid' }, 'edit').routePath,
    ).toBeTruthy();
    expect(
      validateResourceForm({ ...menu, routePath: '/' + 'a'.repeat(256) }, 'edit').routePath,
    ).toBeTruthy();
    expect(
      validateResourceForm({ ...menu, component: 'a'.repeat(257) }, 'edit').component,
    ).toBeTruthy();
    expect(validateResourceForm({ ...menu, icon: 'x'.repeat(129) }, 'edit').icon).toBeTruthy();
    expect(validateResourceForm({ ...menu, sortNo: 2147483648 }, 'edit').sortNo).toBeTruthy();
    expect(validateResourceForm({ ...menu, sortNo: 2147483647 }, 'edit')).toEqual({});
    const api = {
      ...menu,
      resourceType: 'API' as const,
      httpMethod: 'GET',
      perms: 'report:list',
      apiPattern: '/' + 'x'.repeat(512),
    };
    expect(validateResourceForm(api, 'edit').apiPattern).toBeTruthy();
  });
  it('validates create fields by resource type', () => {
    const invalid = validateResourceForm(
      emptyResourceForm({
        resourceCode: 'Bad Code',
        resourceName: '',
        resourceType: 'API',
        httpMethod: '',
        apiPattern: 'system/user',
      }),
      'create',
    );
    expect(invalid.resourceCode).toContain('小写字母开头');
    expect(invalid.resourceName).toBe('请输入资源名称');
    expect(invalid.perms).toBe('请输入权限标识');
    expect(invalid.httpMethod).toBe('请选择 HTTP 方法');
    expect(invalid.apiPattern).toBe('API 路径需以 / 开头');

    const menuErrors = validateResourceForm(
      emptyResourceForm({
        resourceCode: 'system:demo:list',
        resourceName: '演示',
        resourceType: 'MENU',
        perms: '',
        routePath: 'system/demo',
        component: '',
      }),
      'create',
    );
    expect(menuErrors.perms).toBeUndefined();
    expect(menuErrors.routePath).toBe('路由路径需以 / 开头');
    expect(menuErrors.component).toBe('请输入组件路径');
  });

  it('accepts a valid API resource', () => {
    const errors = validateResourceForm(
      emptyResourceForm({
        parentId: '2',
        resourceType: 'API',
        scope: 'T',
        resourceCode: 'system:user:api:page',
        resourceName: '用户分页',
        perms: 'system:user:list',
        httpMethod: 'GET',
        apiPattern: '/system/user/page',
        sortNo: 10,
      }),
      'create',
    );
    expect(errors).toEqual({});
  });

  it('clears hidden fields when switching resource type', () => {
    const apiForm = applyResourceType(
      emptyResourceForm({
        resourceType: 'API',
        perms: 'system:user:list',
        routePath: '/ignored',
        component: 'ignored',
        icon: 'users',
        httpMethod: 'GET',
        apiPattern: '/system/user/page',
        visible: false,
      }),
      'BUTTON',
    );
    expect(apiForm.perms).toBe('system:user:list');
    expect(apiForm.routePath).toBe('');
    expect(apiForm.component).toBe('');
    expect(apiForm.icon).toBe('');
    expect(apiForm.httpMethod).toBe('');
    expect(apiForm.apiPattern).toBe('');
    expect(apiForm.visible).toBe(true);

    const menuForm = applyResourceType(apiForm, 'MENU');
    expect(menuForm.perms).toBe('system:user:list');
    expect(menuForm.routePath).toBe('');
    expect(menuForm.component).toBe('');
    expect(menuForm.icon).toBe('');

    const dirForm = applyResourceType(
      emptyResourceForm({
        resourceType: 'MENU',
        perms: 'system:demo:list',
        routePath: '/system/demo',
        component: 'system/demo/index',
        icon: 'grid',
      }),
      'DIR',
    );
    expect(dirForm.perms).toBe('');
    expect(dirForm.routePath).toBe('/system/demo');
    expect(dirForm.component).toBe('');
    expect(dirForm.icon).toBe('grid');
  });

  it('builds type-specific create payloads', () => {
    expect(
      toCreateResourceInput(
        emptyResourceForm({
          parentId: '2',
          resourceType: 'API',
          resourceCode: ' system:user:api:page ',
          resourceName: ' 用户分页 ',
          perms: ' system:user:list ',
          httpMethod: 'GET',
          apiPattern: ' /system/user/page ',
          routePath: '/should-not-send',
          component: 'should-not-send',
        }),
      ),
    ).toEqual({
      parentId: '2',
      resourceType: 'API',
      scope: 'T',
      resourceCode: 'system:user:api:page',
      resourceName: '用户分页',
      sortNo: 0,
      visible: true,
      perms: 'system:user:list',
      httpMethod: 'GET',
      apiPattern: '/system/user/page',
    });

    expect(
      toCreateResourceInput(
        emptyResourceForm({
          resourceType: 'BUTTON',
          resourceCode: 'system:user:create',
          resourceName: '新建用户',
          perms: 'system:user:create',
        }),
      ),
    ).not.toHaveProperty('routePath');
  });

  it('builds update payloads that omit irrelevant type fields', () => {
    const payload = toUpdateResourceInput(
      '21',
      formFromResource({
        id: '21',
        resourceType: 'BUTTON',
        scope: 'T',
        resourceCode: 'system:user:create',
        resourceName: ' 新建用户 ',
        perms: ' system:user:create ',
        routePath: '/stale',
        component: 'stale',
        icon: 'stale',
        httpMethod: 'POST',
        apiPattern: '/stale',
        sortNo: 30,
        visible: false,
        status: 'DISABLED',
      } as Resource),
    );

    expect(payload).toEqual({
      id: '21',
      resourceName: '新建用户',
      sortNo: 30,
      visible: false,
      status: 'DISABLED',
      perms: 'system:user:create',
    });
    expect(payload).not.toHaveProperty('routePath');
    expect(payload).not.toHaveProperty('apiPattern');
  });

  it('includes the loaded resource revision in update payloads', () => {
    const payload = toUpdateResourceInput(
      '21',
      formFromResource({
        id: '21',
        revision: '7',
        resourceType: 'BUTTON',
        scope: 'T',
        resourceCode: 'system:user:create',
        resourceName: '新建用户',
        perms: 'system:user:create',
        sortNo: 30,
        visible: false,
        status: 'DISABLED',
      } as Resource),
      '7',
    );

    expect(payload).toHaveProperty('expectedRevision', '7');
  });
});
