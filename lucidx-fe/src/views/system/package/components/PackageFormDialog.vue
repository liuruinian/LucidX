<script lang="ts" setup>
import { isAxiosError } from 'axios';
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { getMenuTree } from '@/api/menu';
import { createPackage, getPackage, previewPackageImpact, updatePackage } from '@/api/package';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { ProductPackage, ProductPackageImpact, Resource } from '@/types/system';
import {
  availablePackageIds,
  filterPackageTree,
  sameIds,
  selectableIdsFromResources,
  validateImpact,
} from '../packageTree';
import PackageResourcePicker from './PackageResourcePicker.vue';
import PackageImpactDialog from './PackageImpactDialog.vue';

const props = defineProps<{
  mode: 'create' | 'copy' | 'edit' | 'view';
  target?: ProductPackage;
  canReadMenu: boolean;
}>();
const emit = defineEmits<{ close: []; saved: [code?: string] }>();
const title = { create: '新建产品包', copy: '复制产品包', edit: '编辑产品包', view: '产品包详情' };
const viewing = props.mode === 'view';
const editing = props.mode === 'edit';
const copying = props.mode === 'copy';
const detail = ref<Awaited<ReturnType<typeof getPackage>>>();
const nodes = ref<Resource[]>([]);
const original = ref<string[]>([]);
const selected = ref<string[]>([]);
const code = ref(''),
  name = ref(''),
  remark = ref('');
const loading = ref(true),
  saving = ref(false),
  previewing = ref(false);
const incomplete = ref(0),
  acknowledged = ref(false);
const error = ref(''),
  loadError = ref('');
const form = ref<HTMLFormElement>(),
  alert = ref<HTMLElement>();
const invalid = ref<'code' | 'name' | 'remark' | 'resources'>();
const pending = ref<ProductPackageImpact>();
const busy = computed(() => saving.value || previewing.value);
const changed = computed(
  () =>
    !editing ||
    !detail.value ||
    detail.value.packageName !== name.value.trim() ||
    (detail.value.remark ?? '') !== remark.value.trim() ||
    !sameIds(selected.value, detail.value.resourceIds),
);
const editable = computed(
  () =>
    !viewing &&
    props.canReadMenu &&
    !loading.value &&
    !loadError.value &&
    !busy.value &&
    (!incomplete.value || acknowledged.value) &&
    changed.value &&
    selected.value.length <= 2000,
);
const resources = computed(() => {
  const map = new Map<string, Resource>();
  const walk = (item: Resource) => {
    map.set(item.id, item);
    item.children?.forEach(walk);
  };
  nodes.value.forEach(walk);
  return map;
});
let request = 0;
let closed = false;

function message(cause: unknown, fallback: string) {
  return cause instanceof Error && !isAxiosError(cause) && cause.message ? cause.message : fallback;
}
function close() {
  if (saving.value) return;
  closed = true;
  request++;
  emit('close');
}

async function load() {
  const id = ++request;
  loading.value = true;
  loadError.value = '';
  error.value = '';
  pending.value = undefined;
  acknowledged.value = false;
  incomplete.value = 0;
  detail.value = undefined;
  try {
    const [record, tree] = await Promise.all([
      props.target ? getPackage(props.target.id) : Promise.resolve(undefined),
      props.canReadMenu ? getMenuTree() : Promise.resolve([] as Resource[]),
    ]);
    if (id !== request) return;
    if (
      props.target &&
      (!record || record.id !== props.target.id || record.packageCode !== props.target.packageCode)
    )
      throw new Error('目标产品包已变化，请刷新列表核对。');
    if (!Array.isArray(tree)) throw new Error('资源目录不完整，请重新读取。');
    detail.value = record;
    nodes.value = filterPackageTree(tree);
    code.value = copying ? '' : (record?.packageCode ?? '');
    name.value =
      copying && record
        ? record.packageName.slice(0, 124) + '（副本）'
        : (record?.packageName ?? '');
    remark.value = record?.remark ?? '';
    const baseline = record?.resourceIds ?? [];
    const allowed = availablePackageIds(nodes.value);
    const snapshot = selectableIdsFromResources(nodes.value, baseline);
    original.value = copying ? snapshot.filter((item) => allowed.has(item)) : snapshot;
    selected.value = [...original.value];
    if (props.canReadMenu) incomplete.value = baseline.length - original.value.length;
  } catch (cause) {
    if (id === request) loadError.value = message(cause, '产品包资料或资源目录读取失败，请重试。');
  } finally {
    if (id === request) loading.value = false;
  }
}
watch(
  [code, name, remark, selected, acknowledged],
  () => {
    pending.value = undefined;
    error.value = '';
    invalid.value = undefined;
  },
  { flush: 'sync' },
);

function validate() {
  if (!editing && !/^[a-z][a-z0-9_-]{1,63}$/.test(code.value.trim())) {
    invalid.value = 'code';
    return '产品包编码为 2 至 64 位，以小写字母开头，可含小写字母、数字、下划线和短横线。';
  }
  if (!name.value.trim() || name.value.trim().length > 128) {
    invalid.value = 'name';
    return '请填写产品包名称，最多 128 个字符。';
  }
  if (remark.value.trim().length > 500) {
    invalid.value = 'remark';
    return '备注不能超过 500 个字符。';
  }
  if (!selected.value.length) {
    invalid.value = 'resources';
    return '请至少选择一个可用资源。';
  }
  return '';
}
async function apply(impact: ProductPackageImpact) {
  const source = detail.value;
  if (
    !source ||
    !editing ||
    closed ||
    saving.value ||
    !validateImpact(impact, source.id, source.resourceIds, selected.value)
  )
    return;
  saving.value = true;
  try {
    const result = await updatePackage({
      id: source.id,
      packageName: name.value.trim(),
      remark: remark.value.trim(),
      resourceIds: [...selected.value],
      expectedRevision: source.revision,
      expectedImpact: impact,
    });
    if (!result || result.packageId !== source.id)
      throw new Error('未能核对保存结果，请重新读取。');
    emit('saved');
  } catch (cause) {
    pending.value = undefined;
    error.value = message(cause, '未确认保存结果，请重新读取产品包并核对。');
  } finally {
    saving.value = false;
  }
}
async function save() {
  if (!editable.value || pending.value) return;
  error.value = validate();
  if (error.value) {
    await nextTick();
    (form.value?.querySelector<HTMLElement>('[aria-invalid="true"]') ?? alert.value)?.focus();
    return;
  }
  const selection = [...selected.value];
  try {
    if (!editing) {
      saving.value = true;
      await createPackage({
        packageCode: code.value.trim(),
        packageName: name.value.trim(),
        remark: remark.value.trim(),
        resourceIds: selection,
      });
      emit('saved', code.value.trim());
      return;
    }
    const source = detail.value;
    if (!source) return;
    previewing.value = true;
    const result = await previewPackageImpact({
      packageId: source.id,
      resourceIds: selection,
      expectedRevision: source.revision,
    });
    if (closed || !sameIds(selected.value, selection)) return;
    if (!validateImpact(result, source.id, source.resourceIds, selection))
      throw new Error('返回的影响预览与当前选择不一致，请重新读取后核对。');
    if (result.changed) {
      pending.value = result;
      return;
    }
    await apply(result);
  } catch (cause) {
    if (!closed)
      error.value = message(
        cause,
        editing ? '读取影响失败，尚未保存，请重试。' : '创建结果未确认，请刷新列表核对。',
      );
  } finally {
    previewing.value = false;
    saving.value = false;
  }
}
watch(error, async (value) => {
  if (value && !invalid.value) {
    await nextTick();
    alert.value?.focus();
  }
});
onMounted(load);
onBeforeUnmount(() => {
  closed = true;
  request++;
});
</script>
<template>
  <LxDialog
    :open="true"
    :title="title[mode]"
    :description="
      copying
        ? '复制资料与可用资源。请填写新的编码和名称，原租户绑定不会复制。'
        : viewing
          ? '查看产品包资料及已选择的企业资源。'
          : '只显示企业可用资源。产品包限定授权范围，不会自动扩充既有角色权限。'
    "
    width="850px"
    :dismissible="!saving && !pending"
    :close-on-outside="viewing"
    @update:open="
      (val) => {
        if (!val) close();
      }
    "
  >
    <p v-if="loading" class="muted" role="status">正在读取产品包资料…</p>
    <div v-else-if="loadError" class="error" role="alert">
      {{ loadError }} <LxButton size="sm" @click="load">重试</LxButton>
    </div>
    <form
      v-else
      ref="form"
      id="package-editor"
      class="package-form"
      :inert="busy || !!pending"
      novalidate
      @submit.prevent="save"
    >
      <div v-if="error" ref="alert" role="alert" class="error" tabindex="-1">
        {{ error }}
        <LxButton v-if="editing && !invalid" size="sm" @click="load">重新读取产品包</LxButton>
      </div>
      <dl v-if="viewing && detail" class="details">
        <dt>产品包名称</dt>
        <dd>{{ detail.packageName }}</dd>
        <dt>产品包编码</dt>
        <dd>{{ detail.packageCode }}</dd>
        <dt>备注</dt>
        <dd>{{ detail.remark || '未填写' }}</dd>
        <dt>绑定企业</dt>
        <dd>{{ detail.tenantCount }} 家</dd>
        <dt>资源数量</dt>
        <dd>
          共 {{ detail.totalResourceCount }} 项 · 目录/菜单 {{ detail.menuCount }} · 按钮
          {{ detail.buttonCount }} · 接口 {{ detail.apiCount }}
        </dd>
      </dl>
      <div v-else class="fields">
        <label
          >产品包编码
          <LxInput
            v-model="code"
            :disabled="editing"
            :invalid="invalid === 'code'"
            aria-label="产品包编码"
            autocomplete="off"
            autocapitalize="none"
            spellcheck="false"
            placeholder="如 basic_plan"
          />
        </label>
        <label
          >产品包名称
          <LxInput
            v-model="name"
            :invalid="invalid === 'name'"
            aria-label="产品包名称"
            placeholder="请输入产品包名称"
          />
        </label>
        <label class="remark"
          >备注<LxInput
            v-model="remark"
            :invalid="invalid === 'remark'"
            aria-label="产品包备注"
            placeholder="适用场景或备注（选填）"
        /></label>
      </div>
      <div v-if="incomplete" class="warning" role="alert">
        <span
          >原有 {{ incomplete }} 项资源{{
            copying ? '已停用或' : ''
          }}不在当前企业资源目录，请重新核对。</span
        >
        <label v-if="!viewing"
          ><input v-model="acknowledged" type="checkbox" aria-label="确认排除不可用资源" />
          {{ copying ? '仅复制可用项' : '确认从产品包中移除目录外资源' }}</label
        >
        <LxButton size="sm" @click="load">重新读取目录</LxButton>
      </div>
      <PackageResourcePicker
        v-if="canReadMenu"
        v-model="selected"
        :nodes="nodes"
        :original="original"
        :readonly="viewing"
      />
      <p v-else class="muted">当前账号无菜单目录查看权限，只显示套餐资料与统计。</p>
    </form>
    <template #footer>
      <p v-if="previewing" class="muted progress" role="status">正在核对影响…</p>
      <LxButton variant="ghost" :disabled="saving" @click="close">{{
        viewing ? '关闭' : '取消'
      }}</LxButton>
      <LxButton
        v-if="!viewing"
        type="submit"
        form="package-editor"
        :disabled="!editable || !!pending"
        :loading="busy && !pending"
        variant="primary"
        >{{ editing ? '保存产品包' : '创建产品包' }}</LxButton
      >
    </template>
  </LxDialog>
  <PackageImpactDialog
    v-if="pending"
    :impact="pending"
    :resources="resources"
    :selection="selected"
    :name="name"
    :code="code"
    :saving="saving"
    @cancel="pending = undefined"
    @confirm="apply(pending)"
  />
</template>
<style scoped lang="scss">
.package-form,
.fields,
label,
.details {
  display: grid;
  align-content: start;
  min-width: 0;
  gap: var(--c-s3);
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
}
.package-form {
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s4);
}
.fields {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
label {
  gap: var(--c-s1);
}
.remark {
  grid-column: 1/-1;
}
.details {
  grid-template-columns: auto minmax(0, 1fr);
  margin: 0;
  gap: var(--c-s2) var(--c-s4);
  dt {
    color: var(--c-ink-500);
  }
  dd {
    margin: 0;
  }
}
.error,
.warning {
  display: flex;
  gap: var(--c-s2);
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-sm);
}
.warning {
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
  label {
    display: block;
  }
}
.muted {
  margin: 0;
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
}
.progress {
  margin-right: auto;
}
@media (max-width: 640px) {
  .fields {
    grid-template-columns: minmax(0, 1fr);
  }
  .progress {
    display: none;
  }
}
</style>
