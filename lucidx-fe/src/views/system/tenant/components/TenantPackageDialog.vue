<script lang="ts" setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { getMenuTree } from '@/api/menu';
import { getPackageOptions } from '@/api/package';
import { bindTenantPackage, getTenantPackageConfig, previewTenantPackage } from '@/api/tenant';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { toast } from '@/composables/useToast';
import type {
  ProductPackageOption,
  Resource,
  Tenant,
  TenantPackageConfig,
  TenantPackagePreview,
} from '@/types/system';
import {
  buildPackagePreviewTree,
  collectPreviewDefaultExpandedIds,
  collectPreviewExpandableIds,
} from '@/views/system/package/packageTree';
import { tenantError, tenantKind } from '../tenantForm';
import PackagePreviewTree from './PackagePreviewTree.vue';

defineOptions({ name: 'TenantPackageDialog' });

const props = withDefaults(defineProps<{ tenant: Tenant | null; canReadMenu?: boolean }>(), {
  canReadMenu: true,
});
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const previewError = ref('');
const options = ref<ProductPackageOption[]>([]);
const menuResources = ref<Resource[]>([]);
const config = ref<TenantPackageConfig>();
const preview = ref<TenantPackagePreview>();
const previewLoading = ref(false);
const previewExpandedIds = ref<string[]>([]);
const selectedPackageId = ref('');
const confirmed = ref(false);
let request = 0;
let previewToken = 0;

const selectOptions = computed(() => [
  { value: '', label: '未绑定产品包' },
  ...options.value.map((item) => ({
    value: item.id,
    label: item.packageName + '（' + item.packageCode + '）',
  })),
]);
const previewTree = computed(() =>
  buildPackagePreviewTree(menuResources.value, preview.value?.packageResourceIds ?? []),
);
const changed = computed(() => (config.value?.packageId ?? '') !== selectedPackageId.value);
const needsApproval = computed(
  () =>
    changed.value &&
    !!preview.value &&
    (!selectedPackageId.value ||
      Number(preview.value.removedCount) > 0 ||
      Number(preview.value.roleGrantsToRevoke) > 0),
);
const canSubmit = computed(
  () =>
    open.value &&
    !!config.value &&
    !!preview.value &&
    changed.value &&
    !error.value &&
    !previewError.value &&
    !loading.value &&
    !previewLoading.value &&
    !saving.value &&
    (!needsApproval.value || confirmed.value),
);

function num(value: number | string | null | undefined): number {
  return Number(value ?? 0);
}
function isId(id: unknown) {
  return typeof id === 'string' && /^[1-9]\d*$/.test(id);
}
function isIds(value: unknown) {
  return Array.isArray(value) && value.every(isId) && value.length === new Set(value).size;
}
function validPreview(data: TenantPackagePreview, source: TenantPackageConfig, selected: string) {
  return (
    data?.tenantId === source.tenantId &&
    (data.sourcePackageId ?? null) === (source.packageId ?? null) &&
    (data.packageId ?? '') === selected &&
    typeof data.sessionVersion === 'string' &&
    /^\d+$/.test(data.sessionVersion) &&
    isIds(data.packageResourceIds) &&
    isIds(data.addedResources) &&
    isIds(data.removedResources) &&
    data.addedCount === data.addedResources.length &&
    data.removedCount === data.removedResources.length &&
    (selected ? !!data.packageName : data.packageResourceIds.length === 0) &&
    [data.effectivePoolCount, data.roleGrantsToRevoke, data.rolesAffected].every((n) =>
      /^\d+$/.test(String(n)),
    ) &&
    typeof data.sessionInvalidated === 'boolean'
  );
}
async function refreshPreview() {
  const source = config.value;
  if (!open.value || !source || saving.value || source.tenantId !== props.tenant?.id) return;
  const token = ++previewToken;
  const selected = selectedPackageId.value;
  preview.value = undefined;
  previewError.value = '';
  previewExpandedIds.value = [];
  confirmed.value = false;
  previewLoading.value = true;
  try {
    const result = await previewTenantPackage(source.tenantId, selected || null);
    if (token !== previewToken) return;
    if ((result?.sourcePackageId ?? null) !== (source.packageId ?? null)) {
      error.value = '原产品包已变化，请重新读取配置。';
      return;
    }
    if (!validPreview(result, source, selected))
      throw new Error('返回的影响预览不完整或与目标不符。');
    preview.value = result;
    previewExpandedIds.value = collectPreviewDefaultExpandedIds(previewTree.value);
  } catch (cause) {
    if (token === previewToken)
      previewError.value = tenantError(cause, '影响预览读取失败，请重试。');
  } finally {
    if (token === previewToken) previewLoading.value = false;
  }
}

async function initialize() {
  const target = props.tenant;
  const key = ++request;
  previewToken++;
  config.value = undefined;
  options.value = [];
  menuResources.value = [];
  confirmed.value = false;
  preview.value = undefined;
  previewExpandedIds.value = [];
  previewError.value = '';
  error.value = '';
  loading.value = false;
  previewLoading.value = false;
  selectedPackageId.value = '';
  if (!open.value || !target || tenantKind(target) === 'PLATFORM') return;
  loading.value = true;
  try {
    const [cfg, opts, tree] = await Promise.all([
      getTenantPackageConfig(target.id),
      getPackageOptions(),
      props.canReadMenu ? getMenuTree() : Promise.resolve([]),
    ]);
    if (key !== request) return;
    if (
      cfg?.tenantId !== target.id ||
      cfg.tenantCode !== target.tenantCode ||
      cfg.tenantType !== 'ENTERPRISE' ||
      !isIds(cfg.manualResourceIds) ||
      !isIds(cfg.effectiveResourceIds) ||
      !isIds(cfg.packageResourceIds) ||
      !Array.isArray(opts) ||
      opts.some((item) => !isId(item?.id) || !item.packageName || !item.packageCode) ||
      (cfg.packageId != null && !opts.some((item) => item.id === cfg.packageId)) ||
      !Array.isArray(tree)
    ) {
      throw new Error('产品包配置不完整，请重新加载核对。');
    }
    config.value = cfg;
    options.value = opts;
    menuResources.value = tree;
    selectedPackageId.value = cfg.packageId ?? '';
  } catch (cause) {
    if (key === request) error.value = tenantError(cause, '产品包配置读取失败，请重试。');
  } finally {
    if (key === request) loading.value = false;
  }
  if (key === request && config.value) await refreshPreview();
}

watch([open, () => props.tenant?.id, () => props.canReadMenu], initialize, { immediate: true });
onBeforeUnmount(() => {
  request++;
  previewToken++;
});

function choose(id: string) {
  if (saving.value || !config.value || id === selectedPackageId.value) return;
  selectedPackageId.value = id;
  void refreshPreview();
}
function togglePreviewExpand(id: string) {
  const next = new Set(previewExpandedIds.value);
  if (next.has(id)) next.delete(id);
  else next.add(id);
  previewExpandedIds.value = [...next];
}
function expandPreviewAll() {
  previewExpandedIds.value = collectPreviewExpandableIds(previewTree.value);
}
function collapsePreviewAll() {
  previewExpandedIds.value = [];
}

async function submit() {
  const target = props.tenant;
  const impact = preview.value;
  if (
    !canSubmit.value ||
    !target ||
    !impact ||
    target.id !== impact.tenantId ||
    !config.value ||
    !validPreview(impact, config.value, selectedPackageId.value)
  )
    return;
  saving.value = true;
  try {
    const result = await bindTenantPackage(target.id, selectedPackageId.value || null, impact);
    if (result?.tenantId !== target.id || (result.packageId ?? '') !== selectedPackageId.value) {
      throw new Error('未能确认保存结果，请重新读取配置核对。');
    }
    toast('已更新「' + target.tenantName + '」的产品包配置', { type: 'success' });
    open.value = false;
    emit('saved');
  } catch (cause) {
    error.value = tenantError(cause, '未确认保存结果，请重新读取配置后核对。');
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <LxDialog
    v-model:open="open"
    :dismissible="!saving"
    :close-on-outside="false"
    :description="tenant ? `${tenant.tenantName}（${tenant.tenantCode}）` : undefined"
    title="租户产品包配置"
    width="720px"
  >
    <div class="tenant-package-dialog">
      <div v-if="error" class="form-error" role="alert">
        {{ error }} <LxButton size="sm" @click="initialize">重试</LxButton>
      </div>
      <div v-else-if="loading" class="state-box" role="status">正在加载产品包配置…</div>
      <template v-else-if="config">
        <label class="field">
          <span>当前产品包 · {{ config.packageName || '未绑定' }}</span>
          <LxSelect
            :model-value="selectedPackageId"
            @update:model-value="choose"
            :disabled="saving"
            :options="selectOptions"
            filterable
            label="产品包"
          />
        </label>
        <span v-if="!options.length" class="muted">暂无可用产品包。</span>
        <div v-if="previewLoading" role="status" class="state-box">正在核对权限变更…</div>
        <div v-else-if="previewError" role="alert" class="form-error">
          {{ previewError }}
          <LxButton size="sm" @click="refreshPreview">重试预览</LxButton>
        </div>

        <section v-if="preview" aria-label="换包影响预览" class="impact-summary">
          <header class="impact-summary__header">
            <strong>影响预览</strong>
            <span v-if="!changed" class="muted">配置未变更</span>
            <span v-else-if="preview.packageName" class="muted">
              目标套餐：{{ preview.packageName }}
            </span>
            <span v-else class="muted">目标：清空产品包</span>
          </header>
          <dl class="impact-grid">
            <div>
              <dt>变更后权限池</dt>
              <dd>{{ num(preview.effectivePoolCount) }} 个资源</dd>
            </div>
            <div>
              <dt>新增 / 回收资源</dt>
              <dd>+{{ num(preview.addedCount) }} / -{{ num(preview.removedCount) }}</dd>
            </div>
            <div>
              <dt>清理超权角色授权</dt>
              <dd>
                {{ num(preview.roleGrantsToRevoke) }} 行（{{ num(preview.rolesAffected) }} 个角色）
              </dd>
            </div>
            <div>
              <dt>会话影响</dt>
              <dd>{{ preview.sessionInvalidated ? '提交后需重新登录' : '无需重新登录' }}</dd>
            </div>
          </dl>
          <p class="manual-hint">
            手工补充授权 {{ config?.manualResourceIds.length ?? 0 }} 个资源将保留，不受换包影响。
          </p>
        </section>

        <label v-if="needsApproval" class="confirm">
          <input v-model="confirmed" aria-label="确认回收权限" type="checkbox" :disabled="saving" />
          我已核对{{
            selectedPackageId ? '换包' : '解绑'
          }}影响，确认回收权限。已清理的角色授权不会自动恢复。
        </label>
        <section v-if="preview" aria-label="菜单预览" class="menu-preview">
          <header class="menu-preview__header">
            <div class="menu-preview__title">
              <strong>菜单预览</strong>
              <span class="muted">
                {{
                  preview && preview.packageResourceIds.length > 0
                    ? `产品包资源 ${preview.packageResourceIds.length} 项`
                    : '当前无套餐菜单'
                }}
              </span>
            </div>
            <div v-if="previewTree.length" class="menu-preview__actions">
              <LxButton size="sm" variant="ghost" @click="expandPreviewAll">展开全部</LxButton>
              <LxButton size="sm" variant="ghost" @click="collapsePreviewAll">收起全部</LxButton>
            </div>
          </header>
          <div v-if="previewTree.length" class="preview-tree-scroll">
            <PackagePreviewTree
              :expanded-ids="previewExpandedIds"
              :nodes="previewTree"
              @toggle-expand="togglePreviewExpand"
            />
          </div>
          <p v-else-if="!selectedPackageId" class="empty-preview">
            未选择产品包，企业权限池仅保留手工授权。
          </p>
          <p v-else class="empty-preview">
            {{
              canReadMenu
                ? '当前目录没有可显示的套餐菜单。'
                : '当前账号无菜单目录查看权限，请核对上方权限变更数量。'
            }}
          </p>
        </section>
      </template>
    </div>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="open = false">取消</LxButton>
      <LxButton
        :disabled="loading || saving || !!error || selectedPackageId === ''"
        variant="secondary"
        @click="choose('')"
        >清空
      </LxButton>
      <LxButton :disabled="!canSubmit" :loading="saving" variant="primary" @click="submit"
        >提交
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.tenant-package-dialog {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  overflow-wrap: anywhere;
  gap: var(--c-s4);
}
.confirm {
  display: flex;
  gap: var(--c-s2);
  align-items: flex-start;
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-md);
}

.form-error {
  padding: var(--c-s2) var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.state-box {
  padding: var(--c-s8);
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  text-align: center;
}

.field {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.impact-summary,
.menu-preview {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s3);
  padding: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);
}

.impact-summary__header,
.menu-preview__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--c-s3);
  color: var(--c-ink-900);
  font-size: var(--c-text-sm);
}

.menu-preview__title {
  display: flex;
  align-items: baseline;
  gap: var(--c-s2);
}

.menu-preview__actions {
  display: flex;
  align-items: center;
  gap: var(--c-s1);
}

.muted {
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.impact-grid {
  display: grid;
  margin: 0;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s2);

  div {
    padding: var(--c-s2) var(--c-s3);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
  }

  dt {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  dd {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
    font-weight: 600;
    font-variant-numeric: tabular-nums;
  }
}

.manual-hint {
  margin: 0;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  line-height: 1.5;
}

.menu-preview {
  background: var(--c-paper);
}

.preview-tree-scroll {
  max-height: 240px;
  padding-right: var(--c-s1);
  overflow-y: auto;
}

.empty-preview {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

@media (max-width: 767px) {
  .impact-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
