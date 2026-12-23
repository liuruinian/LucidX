<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { changeTenantStatus, deleteTenant, getTenant, getTenantDeletion } from '@/api/tenant';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import type { Tenant, TenantDeletion } from '@/types/system';
import { expired, tenantError, tenantKind } from '../tenantForm';

const props = defineProps<{ tenant: Tenant; action: 'detail' | 'status' | 'delete' }>();
const emit = defineEmits<{ close: []; saved: [message: string] }>();
const detail = ref<Tenant>();
const deletion = ref<TenantDeletion>();
const input = ref('');
const loading = ref(true);
const saving = ref(false);
const error = ref('');
const disabling = computed(() => props.tenant.status === 'ACTIVE');
const verb = computed(() => (disabling.value ? '停用' : '启用'));
const title = computed(() =>
  props.action === 'detail'
    ? '租户详情'
    : props.action === 'delete'
      ? '删除租户'
      : verb.value + '租户',
);
const eligible = computed(
  () =>
    !loading.value &&
    !saving.value &&
    !error.value &&
    tenantKind(props.tenant) === 'ENTERPRISE' &&
    (props.action === 'delete'
      ? !!deletion.value &&
        !deletion.value.blockers.length &&
        input.value === deletion.value.tenantCode
      : props.action === 'status' && !!detail.value && detail.value.status === props.tenant.status),
);
const timeFormat = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
});
let request = 0;
async function load() {
  const seq = ++request;
  error.value = '';
  loading.value = true;
  input.value = '';
  detail.value = undefined;
  deletion.value = undefined;
  const target = props.tenant;
  try {
    if (props.action === 'delete') {
      const result = await getTenantDeletion(target.id);
      if (seq !== request) return;
      if (result.tenantCode !== target.tenantCode || result.tenantName !== target.tenantName)
        throw new Error('租户资料已发生变化，请关闭并刷新列表。');
      deletion.value = result;
    } else {
      const record = await getTenant(target.id);
      if (seq !== request) return;
      if (
        record.tenantCode !== target.tenantCode ||
        record.tenantType !== target.tenantType ||
        (props.action === 'status' &&
          (record.status !== target.status || record.tenantName !== target.tenantName))
      ) {
        throw new Error('目标租户已变化，请关闭并刷新列表后再操作。');
      }
      detail.value = record;
    }
  } catch (cause) {
    if (seq === request) error.value = tenantError(cause, '未能核对租户信息，请重试。');
  } finally {
    if (seq === request) loading.value = false;
  }
}
function close() {
  if (!saving.value) {
    request++;
    emit('close');
  }
}
async function save() {
  if (!eligible.value) return;
  saving.value = true;
  try {
    if (props.action === 'delete' && deletion.value) {
      await deleteTenant(props.tenant.id, deletion.value.revision);
      emit('saved', '租户已删除');
    } else if (props.action === 'status' && detail.value?.revision) {
      await changeTenantStatus(
        props.tenant.id,
        disabling.value ? 'DISABLED' : 'ACTIVE',
        detail.value.revision,
      );
      emit('saved', `租户已${verb.value}`);
    }
  } catch (cause) {
    error.value = tenantError(cause, '未确认操作结果，请重新核对后再操作。');
  } finally {
    saving.value = false;
  }
}
onMounted(load);
onBeforeUnmount(() => {
  request++;
});
</script>
<template>
  <LxDialog
    :open="true"
    :title="title"
    :description="tenant.tenantName + '（' + tenant.tenantCode + '）'"
    width="510px"
    :close-on-outside="action === 'detail'"
    :dismissible="!saving"
    @update:open="
      (v) => {
        if (!v) close();
      }
    "
  >
    <div v-if="error" class="failure" role="alert">
      {{ error }}<LxButton size="sm" @click="load">重试</LxButton>
    </div>
    <p v-else-if="loading" role="status">正在核对租户信息…</p>
    <template v-else-if="action === 'detail' && detail">
      <dl class="details">
        <dt>租户类型</dt>
        <dd>
          {{ tenantKind(detail) === 'PLATFORM' ? '平台' : '企业' }} · {{ detail.isolationMode }}
        </dd>
        <dt>状态</dt>
        <dd>
          <LxStatusTag :status="detail.status" />
          <LxStatusTag v-if="expired(detail.expireAt)" status="EXPIRED" />
        </dd>
        <dt>账号用量</dt>
        <dd>{{ detail.usedAccounts }} / {{ detail.maxUsers ?? '不限' }}（含停用账号）</dd>
        <dt>过期时间</dt>
        <dd>
          {{
            detail.expireAt
              ? timeFormat.format(new Date(detail.expireAt)) + '（北京时间）'
              : '长期有效'
          }}
        </dd>
        <dt>产品包</dt>
        <dd>
          {{
            tenantKind(detail) === 'PLATFORM'
              ? '不适用'
              : (detail.packageName ?? (detail.packageId ? '产品包信息异常' : '未绑定'))
          }}
        </dd>
        <dt>联系人</dt>
        <dd>{{ detail.contactPerson || '未填写' }}</dd>
        <dt>联系电话</dt>
        <dd>{{ detail.contactPhone || '未填写' }}</dd>
        <dt>绑定域名</dt>
        <dd>{{ detail.boundDomain || '未绑定' }}</dd>
      </dl>
    </template>
    <template v-else-if="action === 'status' && detail">
      <p>确认{{ verb }}「{{ detail.tenantName }}」？该租户有 {{ detail.usedAccounts }} 个账号。</p>
      <p class="notice" v-if="disabling">
        停用后企业账号将无法登录，已有会话失效。恢复使用时需重新登录。
      </p>
      <p v-else-if="expired(detail.expireAt)" class="notice">
        租户已过期。启用不会延长有效期，仍需编辑过期时间后才能登录。
      </p>
      <p v-else>启用后，未停用的企业账号可重新登录。原有角色与产品包保持不变。</p>
    </template>
    <template v-else-if="action === 'delete' && deletion">
      <div v-if="deletion.blockers.length" class="notice" role="alert">
        <strong>暂时无法删除</strong>
        <ul>
          <li v-for="reason of deletion.blockers" :key="reason">{{ reason }}</li>
        </ul>
        <p>请先核对关联。如需暂停访问，可先停用企业租户。</p>
      </div>
      <form v-else id="delete-tenant" @submit.prevent="save">
        <p class="notice">
          删除后无法恢复，将移除企业档案及租户权限池。请先另行核对企业业务数据及备份，本次检查仅覆盖平台管理关系和待处理任务。
        </p>
        <label
          >输入租户编码 <strong>{{ tenant.tenantCode }}</strong> 确认删除
          <LxInput
            v-model="input"
            aria-label="确认租户编码"
            :disabled="saving"
            autocomplete="off"
            spellcheck="false"
          />
        </label>
      </form>
    </template>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="close">{{
        action === 'detail' ? '关闭' : '取消'
      }}</LxButton>
      <LxButton
        v-if="action === 'delete'"
        type="submit"
        form="delete-tenant"
        :disabled="!eligible"
        :loading="saving"
        variant="danger"
        >确认删除</LxButton
      >
      <LxButton
        v-else-if="action === 'status'"
        :variant="disabling ? 'danger' : 'primary'"
        :disabled="!eligible"
        :loading="saving"
        @click="save"
        >确认{{ verb }}</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
p,
label,
.failure,
.notice,
dl {
  font-size: var(--c-text-md);
  line-height: var(--c-lh-normal);
  overflow-wrap: anywhere;
}
p {
  margin: 0;
}
p + p,
.notice + label {
  margin-top: var(--c-s3);
}
.notice,
.failure {
  padding: var(--c-s3);
  border-radius: var(--c-r-md);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
.failure {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s2);
  flex-wrap: wrap;
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
}
.details {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: var(--c-s3) var(--c-s4);
  margin: 0;
  dt {
    color: var(--c-ink-500);
  }
  dd {
    margin: 0;
  }
}
label {
  display: block;
  :deep(.lx-input) {
    margin-top: var(--c-s2);
  }
}
</style>
