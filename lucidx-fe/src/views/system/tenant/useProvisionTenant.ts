import { reactive, ref, watch } from 'vue';
import { provisionTenant } from '@/api/saas';
import type { ProvisionTenantInput } from '@/types/saas';
import { codeError, tenantError } from './tenantForm';

function validate(input: ProvisionTenantInput) {
  const invalidCode = codeError(input.tenantCode);
  if (invalidCode) return invalidCode;
  if (!input.tenantName || !input.organizationName) {
    return '请填写租户名称和组织名称';
  }
  if (input.tenantName.length > 128 || input.organizationName.length > 128)
    return '租户名称和组织名称不能超过 128 个字符。';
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
      error.value = tenantError(cause, '未确认开通结果，请保持表单不变并重试。');
    } finally {
      saving.value = false;
    }
  }

  return { form, saving, error, save };
}
