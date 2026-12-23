<script lang="ts" setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import {
  getMembershipDirectory,
  getUserMembership,
  replaceUserMembership,
} from '@/api/organization';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxTreeSelect from '@/components/data/LxTreeSelect.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import type { OrganizationDirectory } from '@/types/organization';
import type { User } from '@/types/system';
import { departmentActive, membershipTree } from '../../organization/organizationTree';
import { userError } from '../userValidation';

const props = defineProps<{ user?: User }>();
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const directory = ref<OrganizationDirectory>({ organizations: [], departments: [], posts: [] });
const departments = ref<string[]>([]);
const posts = ref<string[]>([]);
const primary = ref('');
let request = 0;
const loadedFor = ref('');
const initial = ref('');
const initialPosts = ref<string[]>([]);
const signature = computed(() =>
  JSON.stringify([primary.value, [...departments.value].sort(), [...posts.value].sort()]),
);
const removedPosts = computed(
  () => initialPosts.value.filter((id) => !posts.value.includes(id)).length,
);
const canSave = computed(
  () => !saving.value && !loading.value && !!loadedFor.value && initial.value !== signature.value,
);
const tree = computed(() => membershipTree(directory.value, departments.value));
const selectedOrganizations = computed(
  () =>
    new Set(
      directory.value.departments
        .filter((node) => departments.value.includes(node.id))
        .map((node) => node.organizationId),
    ),
);
const primaryOptions = computed(() =>
  departments.value.map((id) => {
    const node = directory.value.departments.find((value) => value.id === id);
    const organization = directory.value.organizations.find(
      (value) => value.id === node?.organizationId,
    );
    return {
      value: id,
      disabled: !departmentActive(id, directory.value),
      label: `${organization?.organizationName ?? ''} / ${node?.departmentName ?? id}${departmentActive(id, directory.value) ? '' : '（停用）'}`,
    };
  }),
);
const postOptions = computed(() =>
  directory.value.posts.filter((node) => selectedOrganizations.value.has(node.organizationId)),
);

function postActive(organizationId: string, status: string) {
  return (
    status === 'ACTIVE' &&
    directory.value.organizations.find((value) => value.id === organizationId)?.status === 'ACTIVE'
  );
}

watch(departments, (ids) => {
  error.value = '';
  if (!ids.includes(primary.value)) primary.value = ids[0] ?? '';
  posts.value = posts.value.filter((id) => {
    const node = directory.value.posts.find((value) => value.id === id);
    return node && selectedOrganizations.value.has(node.organizationId);
  });
});

async function load() {
  const current = ++request;
  const id = props.user?.id;
  loadedFor.value = '';
  initial.value = '';
  initialPosts.value = [];
  if (!open.value || !id) {
    loading.value = false;
    return;
  }
  loading.value = true;
  error.value = '';
  loadedFor.value = '';
  try {
    const [options, value] = await Promise.all([getMembershipDirectory(), getUserMembership(id)]);
    if (current !== request) return;
    const selected = options.departments.filter((node) => value.departmentIds.includes(node.id));
    const orgIds = new Set(selected.map((node) => node.organizationId));
    const validPrimary =
      value.departmentIds.length === 0
        ? value.primaryDepartmentId == null
        : !!value.primaryDepartmentId && value.departmentIds.includes(value.primaryDepartmentId);
    if (
      !validPrimary ||
      selected.length !== value.departmentIds.length ||
      selected.some(
        (node) => !options.organizations.some((org) => org.id === node.organizationId),
      ) ||
      value.postIds.some(
        (postId) =>
          !options.posts.some((post) => post.id === postId && orgIds.has(post.organizationId)),
      )
    ) {
      throw new Error('组织目录与现有归属不一致，请重新加载后核对。');
    }
    directory.value = options;
    departments.value = [...value.departmentIds];
    posts.value = [...value.postIds];
    primary.value = value.primaryDepartmentId ?? '';
    initial.value = signature.value;
    initialPosts.value = [...posts.value];
    loadedFor.value = id;
  } catch (cause) {
    if (current === request) error.value = userError(cause, '归属加载失败，请重试');
  } finally {
    if (current === request) loading.value = false;
  }
}

watch([open, () => props.user?.id], load, { immediate: true });
onBeforeUnmount(() => {
  request++;
});

async function save() {
  if (!canSave.value || !open.value || !props.user || loadedFor.value !== props.user.id) return;
  error.value = '';
  if (departments.value.length && !departments.value.includes(primary.value)) {
    error.value = '请从已选部门中指定主部门';
    return;
  }
  if (
    departments.value.some((id) => !departmentActive(id, directory.value)) ||
    postOptions.value.some(
      (post) => posts.value.includes(post.id) && !postActive(post.organizationId, post.status),
    )
  ) {
    error.value = '请先取消已停用的部门或岗位，再保存归属。';
    return;
  }
  saving.value = true;
  try {
    await replaceUserMembership(props.user.id, {
      primaryDepartmentId: primary.value || null,
      departmentIds: [...departments.value],
      postIds: [...posts.value],
    });
    open.value = false;
    emit('saved');
  } catch (cause) {
    error.value = userError(cause, '未确认归属保存结果，请重新加载后核对。');
  } finally {
    saving.value = false;
  }
}

defineOptions({ name: 'UserMembershipDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="false"
    :dismissible="!saving"
    :title="`组织归属 · ${user?.username ?? ''}`"
    width="820px"
  >
    <div v-if="error" class="membership-error" role="alert">
      {{ error }}
      <LxButton v-if="!loadedFor" size="sm" @click="load">重试</LxButton>
    </div>
    <LxEmptyState v-if="loading" mode="loading" />
    <div v-else-if="loadedFor" :inert="saving" class="membership-grid">
      <section aria-label="部门归属" class="membership-panel">
        <h3>部门归属</h3>
        <p>可选择多个部门。取消某组织的全部部门时，会同时取消该组织岗位。</p>
        <LxTreeSelect
          :items="tree"
          :model-value="departments"
          @update:model-value="departments = $event"
        />
        <LxEmptyState
          v-if="!directory.departments.length"
          compact
          description="请先在部门管理中建立组织结构。"
          title="暂无部门"
        />
      </section>
      <section aria-label="主部门与岗位" class="membership-panel">
        <h3>主部门</h3>
        <LxSelect
          v-model="primary"
          :disabled="!departments.length"
          :options="primaryOptions"
          filterable
          label="主部门"
          placeholder="先选择部门"
        />
        <h3>岗位</h3>
        <p>仅显示已选部门所属组织的岗位。岗位不会自动授予权限角色。</p>
        <label v-for="post in postOptions" :key="post.id" class="membership-post">
          <input
            v-model="posts"
            :disabled="!postActive(post.organizationId, post.status) && !posts.includes(post.id)"
            :value="post.id"
            type="checkbox"
          />
          <span
            >{{
              directory.organizations.find((value) => value.id === post.organizationId)
                ?.organizationName
            }}
            / {{ post.postName
            }}{{ postActive(post.organizationId, post.status) ? '' : '（停用）' }}</span
          >
        </label>
        <p v-if="!postOptions.length" class="membership-muted">当前已选组织暂无岗位。</p>
      </section>
      <p class="membership-note">
        已选 {{ departments.length }} 个部门、{{ posts.length }}
        个岗位。归属变更后当前租户需重新登录，清空部门会解除全部归属。
        <strong v-if="removedPosts">保存后将同时移除 {{ removedPosts }} 个原有岗位。</strong>
      </p>
    </div>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :disabled="!canSave" :loading="saving" variant="primary" @click="save"
        >保存归属
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.membership-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.membership-panel {
  min-width: 0;
  display: grid;
  align-content: start;
  gap: var(--c-s3);
}

.membership-panel h3 {
  margin: 0;
  color: var(--c-ink-900);
  font-size: var(--c-text-lg);
}

.membership-panel p,
.membership-note {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-md);
  line-height: var(--c-lh-normal);
}

.membership-note {
  grid-column: 1 / -1;
  padding-top: var(--c-s4);
  border-top: 1px solid var(--c-line);
}

.membership-post {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
  min-height: var(--c-h-control);
  color: var(--c-ink-700);
  overflow-wrap: anywhere;
}

.membership-error {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s2);
  padding: var(--c-s3);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  border-radius: var(--c-r-sm);
}

.membership-muted {
  color: var(--c-ink-500);
}

@media (max-width: 767px) {
  .membership-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
