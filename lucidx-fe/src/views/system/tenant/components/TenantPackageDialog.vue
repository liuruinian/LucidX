<script setup lang="ts">
import { computed, ref, watch } from 'vue';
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
import PackagePreviewTree from './PackagePreviewTree.vue';

defineOptions({ name: 'TenantPackageDialog' });

const props = defineProps<{
  tenant: Tenant | null;
}>();

const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();

const loading = ref(false);
const saving = ref(false);
const error = ref('');
const options = ref<ProductPackageOption[]>([]);
const menuResources = ref<Resource[]>([]);
const config = ref<TenantPackageConfig | null>(null);
const preview = ref<TenantPackagePreview | null>(null);
const previewLoading = ref(false);
const previewExpandedIds = ref<string[]>([]);
const selectedPackageId = ref('');
let ready = false;
let previewToken = 0;

const selectOptions = computed(() => [
  { value: '', label: '未绑定产品包' },
  ...options.value.map((item) => ({
    value: item.id,
    label: `${item.packageName}（${item.packageCode}）`,
  })),
]);

const previewTree = computed(() =>
  buildPackagePreviewTree(menuResources.value, preview.value?.packageResourceIds ?? []),
);

function num(value: number | string | null | undefined): number {
  return Number(value ?? 0);
}

async function refreshPreview() {
  if (!props.tenant) return;
  const token = ++previewToken;
  previewLoading.value = true;
  try {
    const result = await previewTenantPackage(props.tenant.id, selectedPackageId.value || null);
    if (token === previewToken) {
      preview.value = result;
      const tree = buildPackagePreviewTree(menuResources.value, result.packageResourceIds);
      previewExpandedIds.value = collectPreviewDefaultExpandedIds(tree);
    }
  } catch (e) {
    if (token === previewToken) {
      error.value = e instanceof Error ? e.message : '影响预览加载失败';
    }
  } finally {
    if (token === previewToken) previewLoading.value = false;
  }
}

async function initialize() {
  if (!props.tenant) return;
  ready = false;
  loading.value = true;
  error.value = '';
  preview.value = null;
  previewExpandedIds.value = [];
  config.value = null;
  try {
    const [cfg, opts, tree] = await Promise.all([
      getTenantPackageConfig(props.tenant.id),
      getPackageOptions(),
      getMenuTree().catch(() => []),
    ]);
    config.value = cfg;
    options.value = opts;
    menuResources.value = tree;
    selectedPackageId.value = cfg.packageId ?? '';
    ready = true;
    await refreshPreview();
  } catch (e) {
    error.value = e instanceof Error ? e.message : '产品包配置加载失败';
  } finally {
    loading.value = false;
  }
}

watch(open, (value) => {
  if (value) void initialize();
  else {
    ready = false;
    previewToken++;
  }
});

watch(selectedPackageId, () => {
  if (open.value && ready) void refreshPreview();
});

function clearSelection() {
  selectedPackageId.value = '';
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
  if (!props.tenant) return;
  saving.value = true;
  error.value = '';
  try {
    await bindTenantPackage(props.tenant.id, selectedPackageId.value || null);
    toast(`已更新「${props.tenant.tenantName}」的产品包配置`, { type: 'success' });
    emit('saved');
    open.value = false;
  } catch (e) {
    error.value = e instanceof Error ? e.message : '产品包配置保存失败';
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <LxDialog
    v-model:open="open"
    title="租户产品包配置"
    :description="tenant ? `${tenant.tenantName}（${tenant.tenantCode}）` : undefined"
    width="720px"
  >
    <div class="tenant-package-dialog">
      <div v-if="error" class="form-error" role="alert">{{ error }}</div>
      <div v-if="loading" class="state-box">正在加载产品包配置…</div>
      <template v-else>
        <label class="field">
          <span>产品包</span>
          <LxSelect
            v-model="selectedPackageId"
            label="产品包"
            :options="selectOptions"
            :disabled="saving"
            filterable
          />
        </label>

        <section v-if="preview" class="impact-summary" aria-label="换包影响预览">
          <header class="impact-summary__header">
            <strong>影响预览</strong>
            <span v-if="previewLoading" class="muted">计算中…</span>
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

        <section class="menu-preview" aria-label="菜单预览">
          <header class="menu-preview__header">
            <div class="menu-preview__title">
              <strong>菜单预览</strong>
              <span class="muted">
                {{
                  preview && preview.packageResourceIds.length > 0
                    ? `套餐闭包 ${preview.packageResourceIds.length} 项`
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
              :nodes="previewTree"
              :expanded-ids="previewExpandedIds"
              @toggle-expand="togglePreviewExpand"
            />
          </div>
          <p v-else class="empty-preview">未选择产品包，企业权限池仅保留手工授权。</p>
        </section>
      </template>
    </div>
    <template #footer>
      <LxButton variant="ghost" @click="open = false">取消</LxButton>
      <LxButton
        variant="secondary"
        :disabled="loading || saving || selectedPackageId === ''"
        @click="clearSelection"
        >清空</LxButton
      >
      <LxButton variant="primary" :loading="saving" :disabled="loading" @click="submit"
        >提交</LxButton
      >
    </template>
  </LxDialog>
</template>

<style scoped lang="scss">
.tenant-package-dialog {
  display: grid;
  gap: var(--c-s4);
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
