<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import type { Resource } from '@/types/system';
import {
  applySelectionToMatches,
  availablePackageIds,
  collectDefaultExpandedIds,
  collectPackageExpandableIds,
  expandedIdsForSelection,
  narrowPackageTree,
  packageStats,
  selectionBreakdown,
  togglePackageSelection,
} from '../packageTree';
import PackageMenuTree from './PackageMenuTree.vue';

const props = defineProps<{ nodes: Resource[]; original: string[]; readonly: boolean }>();
const selection = defineModel<string[]>({ required: true });
const term = ref('');
const kind = ref('');
const linked = ref(true);
const selectedOnly = ref(props.readonly);
const filtered = computed(() => !!term.value.trim() || !!kind.value || selectedOnly.value);
const cascade = computed(() => linked.value && !filtered.value && !props.readonly);
const ids = computed(() => new Set(selection.value));
const allowed = computed(() => availablePackageIds(props.nodes));
const visible = computed(() =>
  narrowPackageTree(
    props.nodes,
    term.value,
    kind.value,
    selectedOnly.value ? ids.value : undefined,
  ),
);
const regions = computed(() => collectPackageExpandableIds(visible.value.nodes));
const opened = ref(
  new Set(
    props.original.length
      ? expandedIdsForSelection(props.nodes, props.original)
      : collectDefaultExpandedIds(props.nodes),
  ),
);
const matchesOpened = ref(new Set(regions.value));
const openNodes = computed(() => (filtered.value ? matchesOpened.value : opened.value));
const stats = computed(() => packageStats(props.nodes, ids.value));
const totals = computed(() => selectionBreakdown(props.nodes, selection.value));
const inactive = computed(() => selection.value.filter((id) => !allowed.value.has(id)).length);
const editableMatches = computed(() =>
  [...visible.value.matches].filter((id) => allowed.value.has(id)),
);
const scroll = ref<HTMLElement>();

watch([term, kind, selectedOnly], () => {
  matchesOpened.value = new Set(regions.value);
  if (scroll.value) scroll.value.scrollTop = 0;
});
function expand(all: boolean) {
  const target = filtered.value ? matchesOpened : opened;
  target.value = new Set(all ? regions.value : []);
}
function toggleExpand(id: string) {
  if (openNodes.value.has(id)) openNodes.value.delete(id);
  else openNodes.value.add(id);
}
function toggle(id: string) {
  if (props.readonly || !visible.value.matches.has(id)) return;
  selection.value = togglePackageSelection(props.nodes, selection.value, id, cascade.value);
}
function apply(mode: 'all' | 'invert' | 'clear') {
  if (props.readonly) return;
  selection.value = applySelectionToMatches(
    props.nodes,
    selection.value,
    visible.value.matches,
    mode,
  );
}
function reset() {
  term.value = '';
  kind.value = '';
  selectedOnly.value = props.readonly;
}
function restore() {
  selection.value = [...props.original];
  reset();
  opened.value = new Set(expandedIdsForSelection(props.nodes, props.original));
}
</script>
<template>
  <section aria-label="产品包资源" class="picker">
    <div class="search">
      <LxInput
        v-model="term"
        aria-label="搜索产品包资源"
        placeholder="名称、编码、权限标识或路径"
        clearable
        @keydown.enter.prevent
      />
      <LxSelect
        v-model="kind"
        label="资源类型"
        :options="[
          { value: '', label: '全部类型' },
          { value: 'DIR', label: '目录' },
          { value: 'MENU', label: '菜单' },
          { value: 'BUTTON', label: '按钮' },
          { value: 'API', label: '接口' },
        ]"
      />
      <label v-if="!readonly" class="switch"
        ><LxSwitch v-model="selectedOnly" label="只看已选" />只看已选</label
      >
      <LxButton
        size="sm"
        variant="ghost"
        :disabled="!term && !kind && selectedOnly === readonly"
        @click="reset"
        >重置筛选</LxButton
      >
    </div>
    <div class="toolbar">
      <div class="group">
        <LxButton size="sm" variant="ghost" @click="expand(true)">展开全部</LxButton>
        <LxButton size="sm" variant="ghost" @click="expand(false)">收起全部</LxButton>
        <label v-if="!readonly" class="switch">
          <LxSwitch
            :model-value="cascade"
            label="节点联动"
            :disabled="filtered"
            @update:model-value="linked = $event"
          />节点联动
        </label>
      </div>
      <div v-if="!readonly" class="group">
        <LxButton size="sm" :disabled="!editableMatches.length" @click="apply('all')">{{
          filtered ? '全选匹配项' : '全选'
        }}</LxButton>
        <LxButton size="sm" :disabled="!editableMatches.length" @click="apply('invert')">{{
          filtered ? '反选匹配项' : '反选'
        }}</LxButton>
        <LxButton
          size="sm"
          :disabled="!editableMatches.some((id) => ids.has(id))"
          title="仅清空当前范围内的可用资源，停用项需单独移除"
          @click="apply('clear')"
          >{{ filtered ? '清空匹配项' : '清空' }}</LxButton
        >
        <LxButton v-if="original.length" size="sm" variant="ghost" @click="restore"
          >恢复原选择</LxButton
        >
      </div>
    </div>
    <p class="hint">
      <template v-if="readonly">只展示已选资源及其所在路径。</template>
      <template v-else-if="filtered"
        >筛选时仅操作匹配的可用资源，隐藏项和上级路径保持不变。</template
      >
      <template v-else>{{
        linked
          ? '联动只向下生效，半选表示部分选择，修改下级不会取消上级。'
          : '逐项选择，修改目录或菜单不会改变下级。'
      }}</template>
    </p>
    <div ref="scroll" class="tree-scroll" tabindex="0" aria-label="产品包资源列表">
      <PackageMenuTree
        v-if="visible.nodes.length"
        :nodes="visible.nodes"
        :matches="visible.matches"
        :selected="ids"
        :allowed="allowed"
        :stats="stats"
        :expanded="openNodes"
        :linked="cascade"
        :readonly="readonly"
        @toggle="toggle"
        @toggle-expand="toggleExpand"
      />
      <p v-else class="empty">{{ filtered ? '没有匹配的资源，请调整筛选。' : '暂无可选资源。' }}</p>
    </div>
    <div class="tree-footer" aria-live="polite">
      <span
        >已选 {{ totals.total }} 个资源 · 目录/菜单 {{ totals.menu }} · 按钮 {{ totals.button }} ·
        接口 {{ totals.api }}</span
      >
      <span>{{
        filtered ? '匹配 ' + visible.matches.size + ' 项' : '可选 ' + allowed.size + ' 项'
      }}</span>
    </div>
    <p v-if="inactive && !readonly" class="warning">
      含 {{ inactive }} 项已停用资源或其下级。批量操作会保留这些项，可逐项取消。
    </p>
    <p v-if="totals.total > 2000" class="warning" role="alert">单个产品包最多选择 2000 项资源。</p>
  </section>
</template>
<style scoped lang="scss">
.picker {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  gap: var(--c-s2);
  font-size: var(--c-text-md);
}
.search {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(120px, 0.45fr) auto auto;
  align-items: center;
  gap: var(--c-s2);
}
.group,
.toolbar,
.switch,
.tree-footer {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--c-s1);
}
.switch {
  gap: var(--c-s2);
  font-size: var(--c-text-sm);
}
.toolbar,
.tree-footer {
  justify-content: space-between;
  gap: var(--c-s2);
}
.hint,
.empty,
.tree-footer,
.warning {
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
  margin: 0;
  line-height: var(--c-lh-normal);
}
.warning {
  color: var(--c-warning-fg);
}
.tree-scroll {
  min-width: 0;
  max-height: clamp(180px, 38dvh, 405px);
  overflow: auto;
  padding: var(--c-s2);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
}
.empty {
  padding: var(--c-s5);
  text-align: center;
}
@media (max-width: 680px) {
  .search {
    grid-template-columns: minmax(0, 1fr) auto;
  }
  .search > :first-child {
    grid-column: 1/-1;
  }
  .search > :last-child {
    justify-self: start;
  }
  .group {
    gap: var(--c-s1);
  }
  .tree-scroll {
    padding: var(--c-s1);
  }
}
</style>
