<script lang="ts" setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { getRoleScopeOptions } from '@/api/role';
import LxButton from '@/components/ui/LxButton.vue';
import LxTreeSelect from '@/components/data/LxTreeSelect.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import type { OrganizationDirectory } from '@/types/organization';
import { membershipTree } from '../../organization/organizationTree';

const organizations = defineModel<string[]>('organizations', { required: true });
const departments = defineModel<string[]>('departments', { required: true });
const emit = defineEmits<{ ready: [value: boolean] }>();
const directory = ref<OrganizationDirectory>({ organizations: [], departments: [], posts: [] });
const loading = ref(true);
const error = ref('');
let request = 0;
const tree = computed(() => membershipTree(directory.value, departments.value));

async function load() {
  const current = ++request;
  loading.value = true;
  error.value = '';
  emit('ready', false);
  try {
    const result = await getRoleScopeOptions();
    if (request !== current) return;
    directory.value = result;
    emit('ready', true);
  } catch (cause) {
    if (request === current)
      error.value = cause instanceof Error ? cause.message : '范围目录加载失败，请重试';
  } finally {
    if (request === current) loading.value = false;
  }
}

onMounted(load);
onBeforeUnmount(() => {
  request++;
  emit('ready', false);
});
</script>

<template>
  <section aria-label="自定义数据范围" class="scope-fields">
    <p>组织与部门按并集生效。勾选组织覆盖该组织；勾选部门只覆盖该部门，不自动选择子部门。</p>
    <div v-if="error" class="scope-error" role="alert">
      {{ error }}
      <LxButton size="sm" @click="load">重试</LxButton>
    </div>
    <LxEmptyState v-if="loading" mode="loading" />
    <template v-else-if="!error">
      <fieldset>
        <legend>指定组织</legend>
        <label v-for="organization in directory.organizations" :key="organization.id">
          <input
            v-model="organizations"
            :disabled="organization.status !== 'ACTIVE' && !organizations.includes(organization.id)"
            :value="organization.id"
            type="checkbox"
          />
          {{ organization.organizationName
          }}{{ organization.status === 'ACTIVE' ? '' : '（停用）' }}
        </label>
        <p v-if="!directory.organizations.length">暂无组织，请先建立组织目录。</p>
      </fieldset>
      <fieldset>
        <legend>指定部门</legend>
        <LxTreeSelect
          :items="tree"
          :model-value="departments"
          @update:model-value="departments = $event"
        />
      </fieldset>
      <p>
        已选 {{ organizations.length }} 个组织、{{ departments.length }}
        个部门。空范围不会授予数据；变更后旧会话将失效。
      </p>
    </template>
  </section>
</template>

<style lang="scss" scoped>
.scope-fields {
  display: grid;
  gap: var(--c-s3);
  min-width: 0;
  color: var(--c-ink-700);
  font-size: var(--c-text-md);

  p {
    margin: 0;
    color: var(--c-ink-500);
    line-height: var(--c-lh-normal);
    text-wrap: pretty;
  }

  fieldset {
    margin: 0;
    padding: var(--c-s3);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    min-width: 0;
  }

  label {
    display: flex;
    gap: var(--c-s2);
    align-items: center;
    min-height: var(--c-h-control);
    overflow-wrap: anywhere;
  }
}

.scope-error {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s2);
  padding: var(--c-s3);
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
  border-radius: var(--c-r-sm);
}
</style>
