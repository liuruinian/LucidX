import { reactive, ref, watch } from 'vue';
import { provisionTenant } from '@/api/saas';
import type { ProvisionTenantInput } from '@/types/saas';

function validate(input: ProvisionTenantInput) {
  if (!/^[a-z][a-z0-9_-]{1,63}$/.test(input.tenantCode)) {
    return '租户编码需以小写字母开头，仅含小写字母、数字、下划线或短横线，共 2 至 64 个字符';
  }
  if (!input.tenantName || !input.organizationName) {
    return '请填写租户名称和组织名称';
  }
  if (!/^[1-9]\d{0,18}$/.test(input.packageId)) {
    return '请选择产品包';
  }
  if (!/^[a-zA-Z0-9][a-zA-Z0-9_.@-]{2,63}$/.test(input.username)) {
    return '管理员账号应由字母或数字开头，仅含字母、数字和 _.@-，共 3 至 64 个字符';
  }
  const secret = input.password;
  if (!secret.trim() || secret.length < 12 || secret.length > 64) {
    return '初始密码需为 12 至 64 个字符';
  }
  if (new TextEncoder().encode(secret).length > 72) {
    return '初始密码不能超过 72 个 UTF-8 字节';
  }
  return '';
}

export function useProvisionTenant() {
  const form = reactive<ProvisionTenantInput>({
    tenantCode: '',
    tenantName: '',
    packageId: '',
    organizationName: '',
    username: '',
    password: '',
  });
  const saving = ref(false);
  const error = ref('');
  let requestId = '';

  // 键只保留在当前表单实例中。网络中断后原样重试沿用它，修改任何字段视作新请求。
  watch(
    form,
    () => {
      requestId = '';
      error.value = '';
    },
    { flush: 'sync' },
  );

  async function save() {
    if (saving.value) {
      return;
    }

    const command = {
      ...form,
      tenantCode: form.tenantCode.trim(),
      tenantName: form.tenantName.trim(),
      organizationName: form.organizationName.trim(),
      username: form.username.trim(),
    };
    error.value = validate(command);
    if (error.value) {
      return;
    }

    saving.value = true;
    try {
      requestId ||= crypto.randomUUID();
      const created = await provisionTenant(command, requestId);
      form.password = '';
      return created;
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '开通失败，请核对后重试';
    } finally {
      saving.value = false;
    }
  }

  return { form, saving, error, save };
}
