<script lang="ts" setup>
import { isAxiosError } from 'axios';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { assignRoleResources, getRoleGrantView, previewRoleResources } from '@/api/role';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import type { Resource, Role, RoleDiff, RoleGrantView } from '@/types/system';
import {
  collectRoleExpandableIds,
  expandedIdsForRoleSelection,
  filterRoleResourceTree,
  ROLE_RESOURCE_TYPE_LABELS,
  roleGrantStats,
  roleSelectionBreakdown,
  selectableRoleIds,
  searchRoleResources,
  toggleRoleSelection,
} from '../roleTree';
import RoleResourceTree from './RoleResourceTree.vue';

const props = defineProps<{ role: Role; readOnly: boolean }>();
const emit = defineEmits<{ close: []; saved: [] }>();

const view = ref<RoleGrantView>();
const loading = ref(false);
const saving = ref(false);
const loadError = ref('');
const saveError = ref('');
const previewError = ref('');
const previewing = ref(false);
const confirmed = ref(false);
const diff = ref<RoleDiff | null>(null);
const selected = ref<string[]>([]);
const expanded = ref(new Set<string>());
const linked = ref(true);
const query = ref('');
const onlySelected = ref(false);
const filteredExpanded = ref(new Set<string>());
let timer: number | undefined;
let revision = 0;
let closed = false;

const readOnly = computed(() => props.readOnly || view.value?.readOnly === true);
const tree = computed(() => filterRoleResourceTree(view.value?.tree ?? []));
const resources = computed(() => {
  const byId = new Map<string, Resource>();
  const visit = (node: Resource) => {
    byId.set(node.id, node);
    node.children?.forEach(visit);
  };
  tree.value.forEach(visit);
  return byId;
});
const sharedGrants = computed(() => {
  const removedPermissions = new Set(
    diff.value?.removed.map((id) => resources.value.get(id)?.perms).filter(Boolean),
  );
  if (!removedPermissions.size) return [];
  return selected.value.flatMap((id) => {
    const node = resources.value.get(id);
    return node?.perms && removedPermissions.has(node.perms) ? [node] : [];
  });
});
const original = computed(() => view.value?.resourceIds ?? []);
const available = computed(() =>
  selectableRoleIds(
    tree.value,
    readOnly.value ? original.value : (view.value?.selectableIds ?? []),
  ),
);
const allowed = computed(() => new Set(available.value));
const baseline = computed(() => new Set(original.value));
const selectedSet = computed(() => new Set(selected.value));
const stats = computed(() => roleGrantStats(tree.value, selectedSet.value, allowed.value));
const breakdown = computed(() => roleSelectionBreakdown(tree.value, selected.value));
const changed = computed(
  () =>
    selected.value.length !== baseline.value.size ||
    selected.value.some((id) => !baseline.value.has(id)),
);
const filtered = computed(() => Boolean(query.value.trim() || onlySelected.value));
const displayed = computed(() =>
  searchRoleResources(tree.value, query.value, onlySelected.value ? selectedSet.value : undefined),
);
const expandable = computed(() => collectRoleExpandableIds(displayed.value));
const openNodes = computed(() => (filtered.value ? filteredExpanded.value : expanded.value));
const cascade = computed(() => linked.value && !filtered.value);
const editable = computed(() => !!view.value && !readOnly.value && !saving.value && !loading.value);
const canSave = computed(
  () =>
    editable.value &&
    changed.value &&
    !previewing.value &&
    !!diff.value &&
    (!diff.value.removed.length || confirmed.value),
);
const unavailable = computed(() => original.value.filter((id) => !allowed.value.has(id)).length);
const roleLabel = computed(() =>
  [props.role.tenantCode, props.role.roleName, props.role.roleCode].filter(Boolean).join(' / '),
);

function invalidate() {
  revision++;
  window.clearTimeout(timer);
  timer = undefined;
  previewing.value = false;
  diff.value = null;
  confirmed.value = false;
  previewError.value = '';
  saveError.value = '';
}

function close() {
  if (saving.value) return;
  closed = true;
  invalidate();
  emit('close');
}

async function load() {
  if (loading.value || saving.value) return;
  invalidate();
  const request = revision;
  loading.value = true;
  loadError.value = '';
  view.value = undefined;
  query.value = '';
  onlySelected.value = false;
  selected.value = [];
  try {
    const result = await getRoleGrantView(props.role.id);
    if (closed || request !== revision) return;
    view.value = result;
    selected.value = available.value.filter((id) => baseline.value.has(id));
    expanded.value = new Set(expandedIdsForRoleSelection(tree.value, selected.value));
  } catch (error) {
    if (!closed)
      loadError.value =
        error instanceof Error && !isAxiosError(error)
          ? error.message
          : '读取授权失败，请检查网络连接后重试。';
  } finally {
    loading.value = false;
  }
}

function matchesPreview(result: RoleDiff) {
  const added = selected.value.filter((id) => !baseline.value.has(id));
  const removed = original.value.filter((id) => !selectedSet.value.has(id));
  const serverAdded = new Set(result.added),
    serverRemoved = new Set(result.removed);
  return (
    result.total === selected.value.length &&
    added.length === serverAdded.size &&
    removed.length === serverRemoved.size &&
    added.every((id) => serverAdded.has(id)) &&
    removed.every((id) => serverRemoved.has(id))
  );
}

async function preview() {
  if (!editable.value || previewing.value || !changed.value) return;
  invalidate();
  const request = revision;
  previewing.value = true;
  try {
    const result = await previewRoleResources(
      props.role.id,
      [...selected.value],
      [...original.value],
    );
    if (request !== revision || closed) return;
    if (!matchesPreview(result)) {
      previewError.value = '服务端预览与勾选不一致，请重新加载授权后核对。';
      return;
    }
    diff.value = result;
  } catch (error) {
    if (request === revision && !closed)
      previewError.value =
        error instanceof Error && !isAxiosError(error) ? error.message : '授权预览失败，请重试。';
  } finally {
    if (request === revision) previewing.value = false;
  }
}

function change(ids: string[]) {
  if (!editable.value) return;
  invalidate();
  selected.value = ids;
  if (changed.value) timer = window.setTimeout(() => void preview(), 250);
}

function toggle(id: string) {
  change(toggleRoleSelection(tree.value, selected.value, id, cascade.value, allowed.value));
}

function toggleExpand(id: string) {
  const set = openNodes.value;
  if (set.has(id)) set.delete(id);
  else set.add(id);
}

function expandAll(open: boolean) {
  const target = filtered.value ? filteredExpanded : expanded;
  target.value = new Set(open ? expandable.value : []);
}

function resourceLabel(id: string) {
  const item = resources.value.get(id);
  return item
    ? ROLE_RESOURCE_TYPE_LABELS[item.resourceType] +
        ' · ' +
        item.resourceName +
        '（' +
        item.resourceCode +
        '）'
    : '范围外资源 ' + id;
}

function removeSharedGrants() {
  const others = new Set(sharedGrants.value.map((node) => node.id));
  change(selected.value.filter((id) => !others.has(id)));
}

async function save() {
  if (!canSave.value) return;
  saving.value = true;
  saveError.value = '';
  try {
    await assignRoleResources(props.role.id, [...selected.value], [...original.value]);
    emit('saved');
  } catch (error) {
    invalidate();
    saveError.value =
      error instanceof Error && !isAxiosError(error)
        ? error.message
        : '未确认保存结果，请重新加载授权核对。';
  } finally {
    saving.value = false;
  }
}

watch(displayed, () => {
  if (filtered.value) expandAll(true);
});
onMounted(load);
onBeforeUnmount(() => {
  closed = true;
  invalidate();
});
</script>

<template>
  <LxDialog
    :open="true"
    :dismissible="!saving"
    :close-on-outside="false"
    :title="readOnly ? '查看授权' : '资源授权'"
    :description="roleLabel"
    width="890px"
    @update:open="
      (value) => {
        if (!value) close();
      }
    "
  >
    <div class="assign-dialog">
      <div v-if="loading" role="status" class="assign-state">正在加载角色授权…</div>
      <div v-else-if="loadError" role="alert" class="assign-alert">
        <span>{{ loadError }}</span>
        <LxButton size="sm" @click="load">重试</LxButton>
      </div>
      <template v-else-if="view">
        <div class="assign-toolbar">
          <LxInput
            v-model="query"
            aria-label="搜索授权资源"
            clearable
            placeholder="搜索资源名称、编码、权限或路径"
          />
          <LxButton
            :disabled="!expandable.length || expandable.every((id) => openNodes.has(id))"
            size="sm"
            variant="ghost"
            @click="expandAll(true)"
            >展开全部</LxButton
          >
          <LxButton :disabled="!openNodes.size" size="sm" variant="ghost" @click="expandAll(false)"
            >收起全部</LxButton
          >
          <label v-if="!readOnly" class="assign-check"
            ><input type="checkbox" v-model="onlySelected" />仅看已选</label
          >
        </div>
        <div v-if="!readOnly" class="assign-actions">
          <label class="assign-check">
            <LxSwitch
              :model-value="cascade"
              :disabled="filtered || saving"
              label="节点联动"
              @update:model-value="linked = $event"
            />
            节点联动
          </label>
          <span class="muted">{{
            filtered
              ? '筛选中仅修改单项，清除筛选恢复联动设置。'
              : linked
                ? '勾选父节点联动下级，半选表示部分授权。'
                : '逐项勾选，父节点不会自动授予下级。'
          }}</span>
          <template v-if="!filtered">
            <LxButton
              :disabled="!editable || selected.length === available.length"
              size="sm"
              @click="change([...available])"
              >全选</LxButton
            >
            <LxButton
              :disabled="!editable || !available.length"
              size="sm"
              @click="change(available.filter((id) => !selectedSet.has(id)))"
              >反选</LxButton
            >
            <LxButton :disabled="!editable || !selected.length" size="sm" @click="change([])"
              >清空</LxButton
            >
          </template>
        </div>
        <p v-else class="muted">全租户只读视图，仅展示已授权资源及其上级路径。</p>
        <p v-if="unavailable" class="assign-warning" role="status">
          已有 {{ unavailable }} 项授权不在当前可用范围内。{{
            readOnly ? '无法展示对应节点。' : '保存时将移除，请逐项核对差集。'
          }}
        </p>
        <div class="assign-tree-shell">
          <div v-if="displayed.length" class="resource-tree">
            <RoleResourceTree
              :nodes="displayed"
              :expanded="openNodes"
              :selected="selectedSet"
              :allowed="allowed"
              :stats="stats"
              :linked="cascade"
              :disabled="!editable"
              @toggle="toggle"
              @toggle-expand="toggleExpand"
            />
          </div>
          <div v-else class="assign-state">
            {{
              filtered
                ? '没有匹配的资源，请调整筛选条件'
                : readOnly
                  ? '该角色暂无授权'
                  : '当前租户暂无可授权资源'
            }}
          </div>
          <footer class="assign-footer" aria-live="polite">
            <span
              >已选 {{ breakdown.total }} 个资源 · 目录/菜单 {{ breakdown.menu }} · 按钮
              {{ breakdown.button }} · 接口 {{ breakdown.api }}</span
            >
            <span v-if="!readOnly">可授权 {{ available.length }} 项</span>
          </footer>
        </div>
        <section v-if="!readOnly" aria-label="授权差集预览" class="diff-panel">
          <div class="diff-heading">
            <strong>授权差集预览</strong>
            <LxButton
              :disabled="!editable || !changed"
              :loading="previewing"
              size="sm"
              @click="preview"
              >预览差集</LxButton
            >
          </div>
          <div v-if="previewError || saveError" class="assign-alert" role="alert">
            <span>{{ previewError || saveError }}</span>
            <LxButton size="sm" title="放弃未保存的勾选并读取最新授权" @click="load"
              >重新加载授权</LxButton
            >
          </div>
          <template v-else-if="diff">
            <p class="diff-summary" aria-live="polite">
              新增 {{ diff.added.length }} 项，移除 {{ diff.removed.length }} 项，保存后共
              {{ diff.total }} 项。
            </p>
            <details v-if="diff.added.length" class="diff-added">
              <summary>新增明细（{{ diff.added.length }}）</summary>
              <ul>
                <li v-for="id in diff.added" :key="id">{{ resourceLabel(id) }}</li>
              </ul>
            </details>
            <details
              v-if="diff.removed.length"
              class="diff-removed"
              :open="diff.removed.length <= 4"
            >
              <summary>移除明细（{{ diff.removed.length }}）</summary>
              <ul>
                <li v-for="id in diff.removed" :key="id">{{ resourceLabel(id) }}</li>
              </ul>
            </details>
            <div v-if="sharedGrants.length" class="shared-grants assign-warning">
              <p>仍有 {{ sharedGrants.length }} 项勾选资源使用同一权限标识，相关操作可能仍可用。</p>
              <ul>
                <li v-for="node in sharedGrants" :key="node.id">
                  {{ node.resourceName }} · <code>{{ node.perms }}</code>
                </li>
              </ul>
              <LxButton size="sm" :disabled="saving" @click="removeSharedGrants"
                >一并移除同标识资源（{{ sharedGrants.length }}）</LxButton
              >
            </div>
          </template>
          <p v-else class="muted" aria-live="polite">
            {{ changed ? '正在核对授权变化…' : '当前勾选与已保存授权一致。' }}
          </p>
        </section>
      </template>
    </div>
    <template #footer>
      <div class="grant-footer">
        <div v-if="!readOnly && changed" class="save-hint">
          <label v-if="diff?.removed.length" class="assign-check">
            <input
              v-model="confirmed"
              :disabled="saving"
              type="checkbox"
              aria-label="确认移除授权"
            />
            {{
              diff.total === 0
                ? '确认清空该角色的全部授权'
                : '已核对并确认移除 ' + diff.removed.length + ' 项授权'
            }}
          </label>
          <span>变更后当前租户旧会话将失效，需重新登录。</span>
        </div>
        <LxButton :disabled="saving" variant="ghost" @click="close">{{
          readOnly ? '关闭' : '取消'
        }}</LxButton>
        <LxButton
          v-if="!readOnly"
          variant="primary"
          :disabled="!canSave"
          :loading="saving"
          @click="save"
          >保存授权</LxButton
        >
      </div>
    </template>
  </LxDialog>
</template>
<style lang="scss" scoped>
.assign-dialog,
.diff-panel {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s3);
  font-size: var(--c-text-md);
  p {
    margin: 0;
    overflow-wrap: anywhere;
  }
}
.assign-toolbar,
.assign-actions,
.assign-check,
.assign-footer,
.diff-heading,
.assign-alert {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s2);
}
.assign-toolbar :deep(.lx-input) {
  flex: 1 1 260px;
}
.assign-check {
  cursor: pointer;
  flex-wrap: nowrap;
}
.assign-check input {
  margin: 0;
  accent-color: var(--c-brand-600);
}
.muted,
.save-hint,
.assign-footer {
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}
.assign-actions .muted {
  flex: 1 1 210px;
}
.assign-tree-shell {
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
}
.resource-tree {
  max-height: clamp(175px, 37dvh, 410px);
  padding: var(--c-s2);
  overflow-y: auto;
  overscroll-behavior: contain;
}
.assign-state {
  padding: var(--c-s5);
  text-align: center;
  color: var(--c-ink-500);
}
.assign-footer,
.diff-panel,
.assign-warning,
.assign-alert {
  padding: var(--c-s2) var(--c-s3);
  background: var(--c-sunken);
}
.assign-footer,
.diff-heading,
.assign-alert {
  justify-content: space-between;
}
.assign-footer {
  border-top: 1px solid var(--c-line);
}
.diff-panel {
  gap: var(--c-s1);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  summary {
    cursor: pointer;
  }
  ul {
    max-height: 138px;
    overflow: auto;
    overflow-wrap: anywhere;
    padding-left: var(--c-s4);
    margin: var(--c-s1) 0;
    font-size: var(--c-text-sm);
  }
}
.shared-grants {
  min-width: 0;
}
.shared-grants code {
  font-family: var(--c-font-mono);
}
.diff-added {
  color: var(--c-success-fg);
}
.diff-removed,
.assign-alert {
  color: var(--c-danger-fg);
}
.assign-alert {
  background: var(--c-danger-bg);
  overflow-wrap: anywhere;
}
.assign-warning {
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
.grant-footer {
  display: flex;
  width: 100%;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--c-s2);
}
.save-hint {
  display: grid;
  gap: var(--c-s1);
  margin-right: auto;
}
.save-hint .assign-check {
  color: var(--c-danger-fg);
  font-size: var(--c-text-md);
}
@media (max-width: 600px) {
  .assign-toolbar :deep(.lx-input) {
    flex-basis: 100%;
  }
  .assign-actions .muted {
    order: 1;
    flex-basis: 100%;
  }
  .save-hint {
    width: 100%;
    font-size: var(--c-text-xs);
  }
  .assign-footer {
    gap: var(--c-s1);
  }
}
</style>
