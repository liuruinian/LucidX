<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { getRolePage } from '@/api/role';
import { bindUserRoles, getUserRoleBindings } from '@/api/user';
import LxPagination from '@/components/data/LxPagination.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { User, UserRoles } from '@/types/system';
import { userError } from '../userValidation';

type Choice = UserRoles['roles'][number];
const props = defineProps<{ user: User; readOnly: boolean }>();
const emit = defineEmits<{ close: []; saved: [] }>();
const current = ref<UserRoles>();
const original = computed(() => new Set(current.value?.roles.map((role) => role.id) ?? []));
const selected = ref(new Map<string, Choice>());
const options = ref<Choice[]>([]);
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const saveError = ref('');
const search = ref('');
const keyword = ref('');
const page = ref(1);
const size = ref(20);
const total = ref<number | string>(0);
const confirmed = ref(false);
let request = 0;
const viewing = computed(() => props.readOnly || current.value?.readOnly === true);
const busy = computed(() => loading.value || saving.value);
const removed = computed(
  () => current.value?.roles.filter((role) => !selected.value.has(role.id)) ?? [],
);
const added = computed(() =>
  [...selected.value.values()].filter((role) => !original.value.has(role.id)),
);
const canSave = computed(
  () =>
    current.value &&
    !viewing.value &&
    !busy.value &&
    !error.value &&
    !saveError.value &&
    selected.value.size <= 2000 &&
    (removed.value.length > 0 || added.value.length > 0) &&
    (removed.value.length === 0 || confirmed.value),
);
const identity = computed(() =>
  [props.user.tenantCode, props.user.username, props.user.nickname].filter(Boolean).join(' / '),
);

async function load(restart = false) {
  if (busy.value) return;
  const key = ++request;
  loading.value = true;
  error.value = '';
  if (restart) {
    current.value = undefined;
    selected.value.clear();
    search.value = keyword.value = '';
    page.value = 1;
    confirmed.value = false;
    saveError.value = '';
  }
  try {
    if (!current.value) {
      const data = await getUserRoleBindings(props.user.id);
      if (key !== request) return;
      current.value = data;
      selected.value = new Map(data.roles.map((role) => [role.id, role]));
    }
    if (viewing.value) return;
    const result = await getRolePage({
      pageNum: page.value,
      pageSize: size.value,
      filters: { keyword: keyword.value },
    });
    if (key !== request) return;
    if (
      !Array.isArray(result.records) ||
      result.records.some(
        (role) =>
          typeof role?.id !== 'string' ||
          !role.roleCode ||
          !role.roleName ||
          !['ACTIVE', 'DISABLED'].includes(role.status),
      )
    ) {
      throw new Error('角色选项不完整，请重新读取。');
    }
    options.value = result.records;
    total.value = result.total;
  } catch (cause) {
    if (key === request) error.value = userError(cause, '角色列表读取失败，请重试。');
  } finally {
    if (key === request) loading.value = false;
  }
}
function query(reset = false) {
  if (busy.value) return;
  if (reset) search.value = '';
  keyword.value = search.value.trim();
  page.value = 1;
  void load();
}
function locked(role: Choice) {
  return busy.value || viewing.value || (role.status !== 'ACTIVE' && !original.value.has(role.id));
}
function toggle(role: Choice) {
  if (locked(role)) return;
  confirmed.value = false;
  if (selected.value.has(role.id)) selected.value.delete(role.id);
  else selected.value.set(role.id, role);
}
function restore() {
  selected.value = new Map((current.value?.roles ?? []).map((role) => [role.id, role]));
  confirmed.value = false;
}
async function save() {
  if (!canSave.value) return;
  saving.value = true;
  try {
    await bindUserRoles(props.user.id, [...selected.value.keys()], [...original.value]);
    emit('saved');
  } catch (cause) {
    saveError.value = userError(cause, '未能确认保存结果，请重新加载角色核对。');
  } finally {
    saving.value = false;
  }
}
function close() {
  if (!saving.value) {
    request++;
    emit('close');
  }
}
onMounted(() => load());
onBeforeUnmount(() => {
  request++;
});
</script>
<template>
  <LxDialog
    :open="true"
    :close-on-outside="false"
    :dismissible="!saving"
    :title="viewing ? '查看角色' : '绑定角色'"
    :description="identity"
    width="740px"
    @update:open="
      (value) => {
        if (!value) close();
      }
    "
  >
    <div class="bindings">
      <section v-if="current" aria-label="已选角色">
        <header>
          <strong>{{ viewing ? '已绑定' : '已选' }} {{ selected.size }} 个角色</strong>
          <LxButton
            v-if="!viewing"
            size="sm"
            variant="ghost"
            :disabled="busy || (!added.length && !removed.length)"
            @click="restore"
            >恢复原选择</LxButton
          >
        </header>
        <div v-if="selected.size" class="selected">
          <span v-for="role in selected.values()" :key="role.id" class="chip">
            <span
              >{{ role.roleName }}（{{ role.roleCode }}）{{
                role.status === 'ACTIVE' ? '' : ' · 停用'
              }}</span
            >
            <button
              v-if="!viewing"
              type="button"
              :aria-label="'移除 ' + role.roleCode"
              :disabled="busy"
              @click="toggle(role)"
            >
              ×
            </button>
          </span>
        </div>
        <p v-else class="note">尚未选择角色。</p>
      </section>
      <form v-if="!viewing && current" class="search" @submit.prevent="query()">
        <LxInput
          v-model="search"
          aria-label="搜索角色"
          clearable
          placeholder="输入角色名称或编码"
        />
        <LxButton type="submit" size="sm" :disabled="busy">查询角色</LxButton>
        <LxButton variant="ghost" size="sm" :disabled="busy" @click="query(true)">重置</LxButton>
      </form>
      <p v-if="error" role="alert" class="failure">
        {{ error }} <LxButton size="sm" @click="load()">重试</LxButton>
      </p>
      <p v-else-if="loading" role="status">正在读取角色…</p>
      <template v-else-if="!viewing && current">
        <div v-if="options.length" class="choices">
          <label v-for="role in options" :key="role.id">
            <input
              type="checkbox"
              :value="role.id"
              :checked="selected.has(role.id)"
              :disabled="locked(role)"
              @change="toggle(role)"
            />
            <span
              >{{ role.roleName }}（{{ role.roleCode }}）{{
                role.status === 'ACTIVE' ? '' : ' · 停用'
              }}</span
            >
          </label>
        </div>
        <p v-else class="note">
          {{ keyword ? '没有匹配的角色，请更换关键字。' : '当前租户暂无可分配角色。' }}
        </p>
        <LxPagination
          v-if="Number(total) > 10"
          v-model:page="page"
          v-model:size="size"
          :disabled="busy"
          :total="total"
          @change="load()"
        />
        <p class="note">
          翻页和筛选会保留勾选。停用角色不能新增绑定，变更角色后当前租户需重新登录。
        </p>
        <p v-if="selected.size > 2000" role="alert" class="failure">
          单个用户最多可绑定 2000 个角色。
        </p>
        <p v-if="removed.length" class="removals">
          将移除 {{ removed.map((role) => role.roleName + '（' + role.roleCode + '）').join('、') }}
        </p>
      </template>
      <p v-if="saveError" class="failure" role="alert">
        {{ saveError }} <LxButton size="sm" @click="load(true)">重新加载角色</LxButton>
      </p>
    </div>
    <template #footer>
      <div class="footer">
        <span v-if="!viewing && current" class="summary" aria-live="polite">
          <label v-if="removed.length"
            ><input
              v-model="confirmed"
              aria-label="确认移除角色"
              type="checkbox"
              :disabled="busy"
            />
            {{ selected.size ? '确认移除 ' + removed.length + ' 个角色' : '确认解除全部角色' }}
          </label>
          <span v-else>{{
            added.length ? '新增 ' + added.length + ' 个角色' : '角色绑定未变化'
          }}</span>
        </span>
        <LxButton :disabled="saving" variant="ghost" @click="close">{{
          viewing ? '关闭' : '取消'
        }}</LxButton>
        <LxButton
          v-if="!viewing"
          :disabled="!canSave"
          :loading="saving"
          variant="primary"
          @click="save"
          >保存</LxButton
        >
      </div>
    </template>
  </LxDialog>
</template>
<style lang="scss" scoped>
.bindings {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s3);
  font-size: var(--c-text-md);
}
header,
.footer,
.search,
.selected,
.chip,
label {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
}
header {
  justify-content: space-between;
  margin-bottom: var(--c-s2);
}
p {
  margin: 0;
  overflow-wrap: anywhere;
}
.selected {
  flex-wrap: wrap;
  max-height: 118px;
  overflow: auto;
}
.chip {
  padding: var(--c-s1) var(--c-s2);
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-sm);
  overflow-wrap: anywhere;
}
.chip button {
  padding: 0 4px;
  color: inherit;
  background: transparent;
  cursor: pointer;
  border: 0;
  font-size: var(--c-text-xl);
}
.choices {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  max-height: clamp(135px, 32dvh, 330px);
  overflow: auto;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
}
.choices label {
  padding: var(--c-s2);
  min-height: 36px;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.choices label:hover {
  background: var(--c-hover);
}
.choices label:has(:disabled) {
  color: var(--c-ink-500);
  cursor: default;
}
input[type='checkbox'] {
  flex-shrink: 0;
  accent-color: var(--c-brand-600);
}
.footer {
  width: 100%;
  justify-content: flex-end;
  flex-wrap: wrap;
}
.note,
.summary {
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
}
.summary {
  margin-right: auto;
}
.removals,
.failure,
.summary label {
  color: var(--c-danger-fg);
}
.removals,
.failure {
  max-height: 110px;
  overflow: auto;
  padding: var(--c-s2);
  background: var(--c-danger-bg);
  border-radius: var(--c-r-sm);
}
@media (max-width: 640px) {
  .choices {
    grid-template-columns: minmax(0, 1fr);
  }
  .summary {
    width: 100%;
  }
  .search {
    flex-wrap: wrap;
  }
}
</style>
