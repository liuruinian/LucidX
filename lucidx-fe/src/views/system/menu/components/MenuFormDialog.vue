<script lang="ts" setup>
import { computed, nextTick, reactive, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import type { Resource, ResourceCreateInput, ResourceUpdateInput } from '@/types/system';
import {
  applyResourceType,
  emptyResourceForm,
  formFromResource,
  hasFormErrors,
  requiresPageTarget,
  toCreateResourceInput,
  toUpdateResourceInput,
  validateResourceForm,
  type ResourceFormErrors,
  type ResourceFormField,
  type ResourceFormMode,
  type ResourceFormState,
} from '../menuForm';
import {
  HTTP_METHOD_OPTIONS,
  RESOURCE_SCOPE_LABELS,
  RESOURCE_SCOPE_OPTIONS,
  RESOURCE_STATUS_OPTIONS,
  RESOURCE_TYPE_LABELS,
  RESOURCE_TYPE_OPTIONS,
  defaultTypeForParent,
  type ResourceParentOption,
} from '../menuTree';

const props = withDefaults(
  defineProps<{
    mode: ResourceFormMode;
    initial?: Resource | null;
    initialParentId?: string;
    parentOptions: ResourceParentOption[];
    occupiedRoutes?: ReadonlyMap<string, string>;
    parentPath?: string;
    saving?: boolean;
    serverError?: string;
  }>(),
  {
    initial: null,
    initialParentId: '0',
    occupiedRoutes: () => new Map<string, string>(),
    parentPath: '根节点',
    saving: false,
    serverError: '',
  },
);

const emit = defineEmits<{
  submit: [payload: ResourceCreateInput | ResourceUpdateInput];
  clearError: [];
}>();

const open = defineModel<boolean>('open', { default: false });
const form = reactive<ResourceFormState>(emptyResourceForm());
const errors = ref<ResourceFormErrors>({});
const formElement = ref<HTMLFormElement>();
const serverAlert = ref<HTMLElement>();

const isEdit = computed(() => props.mode === 'edit');
const initial = computed(() => props.initial);
const parent = computed(() => props.parentOptions.find((option) => option.value === form.parentId));
const typeOptions = computed(() =>
  RESOURCE_TYPE_OPTIONS.filter(({ value }) =>
    parent.value?.kind === 'MENU'
      ? value === 'BUTTON' || value === 'API'
      : value === 'DIR' || value === 'MENU',
  ),
);
const scopeOptions = computed(() =>
  parent.value?.scope === 'P'
    ? RESOURCE_SCOPE_OPTIONS.filter(({ value }) => value === 'P')
    : RESOURCE_SCOPE_OPTIONS,
);
const showPerms = computed(
  () =>
    form.resourceType === 'MENU' || form.resourceType === 'BUTTON' || form.resourceType === 'API',
);
const permsRequired = computed(() => form.resourceType === 'BUTTON' || form.resourceType === 'API');
const showRoute = computed(() => form.resourceType === 'DIR' || form.resourceType === 'MENU');
const routeRequired = computed(() => requiresPageTarget(form));
const showComponent = computed(() => form.resourceType === 'MENU');
const showIcon = computed(() => form.resourceType === 'DIR' || form.resourceType === 'MENU');
const showApi = computed(() => form.resourceType === 'API');
const showVisible = computed(() => form.resourceType === 'DIR' || form.resourceType === 'MENU');
const httpMethodOptions = HTTP_METHOD_OPTIONS.map((method) => ({ value: method, label: method }));

watch(
  () => open.value,
  (value) => {
    if (!value) return;
    errors.value = {};
    if (isEdit.value && props.initial) {
      Object.assign(form, formFromResource(props.initial));
    } else {
      Object.assign(form, emptyResourceForm());
      handleParentChange(props.initialParentId);
    }
  },
  { immediate: true },
);

watch(
  () => props.serverError,
  (message) => {
    if (message && open.value) serverAlert.value?.focus();
  },
  { flush: 'post' },
);

watch(form, () => {
  if (props.serverError) emit('clearError');
  if (!routeRequired.value && form.resourceType === 'MENU') {
    clearError('routePath');
    clearError('component');
  }
});

function handleParentChange(value: string) {
  if (isEdit.value) return;
  const previousKind = parent.value?.kind;
  form.parentId = value;
  const selected = parent.value;
  if (!selected) return;
  clearError('parentId');
  form.scope = selected.scope ?? 'T';
  if (previousKind !== selected.kind) handleTypeChange(defaultTypeForParent(selected.kind));
}

function handleTypeChange(value: string) {
  if (isEdit.value || !typeOptions.value.some((option) => option.value === value)) return;
  Object.assign(form, applyResourceType(form, value as Resource['resourceType']));
  for (const field of Object.keys(errors.value) as ResourceFormField[]) validateField(field);
}

function clearError(field: ResourceFormField) {
  if (errors.value[field]) delete errors.value[field];
}

function validateField(field: ResourceFormField) {
  const result = validateResourceForm(form, props.mode, props.occupiedRoutes);
  if (result[field]) errors.value = { ...errors.value, [field]: result[field] };
  else clearError(field);
}

async function submit() {
  if (props.saving) return;
  const result = validateResourceForm(form, props.mode, props.occupiedRoutes);
  if (!isEdit.value) {
    if (!parent.value) result.parentId = '父节点已失效，请重新选择';
    if (!scopeOptions.value.some((option) => option.value === form.scope))
      result.scope = '平台专属节点下只能创建平台资源';
  }
  errors.value = result;
  if (hasFormErrors(result)) {
    await nextTick();
    formElement.value?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
    return;
  }

  if (isEdit.value && props.initial) {
    emit('submit', toUpdateResourceInput(props.initial.id, form, props.initial.revision));
  } else {
    emit('submit', toCreateResourceInput(form));
  }
}

defineOptions({ name: 'MenuFormDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="false"
    :description="
      isEdit
        ? '修改资源名称、权限标识与类型专属配置；编码、类型、范围与父节点不可修改。'
        : '先选择父节点与资源类型，再填写当前类型需要的配置。'
    "
    :dismissible="!saving"
    :title="isEdit ? '编辑资源' : '新建资源'"
    width="680px"
  >
    <form
      id="resource-form"
      ref="formElement"
      :inert="saving"
      class="resource-form"
      novalidate
      @submit.prevent="submit"
    >
      <p
        v-if="serverError"
        ref="serverAlert"
        class="resource-form__banner"
        role="alert"
        tabindex="-1"
      >
        {{ serverError }}
      </p>

      <div v-if="isEdit && initial" class="resource-form__summary">
        <div class="resource-form__summary-item">
          <span>父节点</span>
          <strong>{{ parentPath }}</strong>
        </div>
        <div class="resource-form__summary-item">
          <span>资源类型</span>
          <strong
            >{{ RESOURCE_TYPE_LABELS[initial.resourceType] }}（{{ initial.resourceType }}）</strong
          >
        </div>
        <div class="resource-form__summary-item">
          <span>资源范围</span>
          <strong>{{ RESOURCE_SCOPE_LABELS[initial.scope] }}（{{ initial.scope }}）</strong>
        </div>
        <div class="resource-form__summary-item">
          <span>资源编码</span>
          <strong class="resource-form__mono">{{ initial.resourceCode }}</strong>
        </div>
        <p class="resource-form__lock-note">资源编码、类型、范围与父节点创建后不可修改。</p>
      </div>

      <section class="resource-form__section">
        <h3 class="resource-form__section-title">基本信息</h3>
        <div class="resource-form__grid">
          <div v-if="!isEdit" class="resource-field resource-field--full">
            <label for="resource-parent">父节点</label>
            <LxSelect
              id="resource-parent"
              :model-value="form.parentId"
              :aria-describedby="errors.parentId ? 'resource-parent-error' : undefined"
              :invalid="Boolean(errors.parentId)"
              :options="parentOptions"
              filterable
              label="父节点"
              @update:model-value="handleParentChange"
            />
            <p class="resource-field__hint">根节点和目录下可建目录或菜单，菜单下可建按钮或接口。</p>
            <p v-if="errors.parentId" id="resource-parent-error" class="resource-field__error">
              {{ errors.parentId }}
            </p>
          </div>

          <template v-if="!isEdit">
            <div class="resource-field">
              <label for="resource-type">资源类型 <i>*</i></label>
              <LxSelect
                id="resource-type"
                :model-value="form.resourceType"
                :options="typeOptions"
                label="资源类型"
                @update:model-value="handleTypeChange"
              />
            </div>
            <div class="resource-field">
              <label for="resource-scope">资源范围 <i>*</i></label>
              <LxSelect
                id="resource-scope"
                v-model="form.scope"
                :invalid="Boolean(errors.scope)"
                :options="scopeOptions"
                :disabled="scopeOptions.length === 1"
                label="资源范围"
                @update:model-value="clearError('scope')"
              />
              <p v-if="scopeOptions.length === 1" class="resource-field__hint">
                继承父节点的平台专属范围。
              </p>
              <p v-if="errors.scope" class="resource-field__error">{{ errors.scope }}</p>
            </div>
          </template>

          <div class="resource-field">
            <label for="resource-name">资源名称 <i>*</i></label>
            <LxInput
              id="resource-name"
              v-model="form.resourceName"
              :aria-describedby="errors.resourceName ? 'resource-name-error' : undefined"
              :invalid="Boolean(errors.resourceName)"
              autocomplete="off"
              placeholder="如 租户管理"
              @blur="validateField('resourceName')"
              @update:model-value="clearError('resourceName')"
            />
            <p v-if="errors.resourceName" id="resource-name-error" class="resource-field__error">
              {{ errors.resourceName }}
            </p>
          </div>

          <div v-if="!isEdit" class="resource-field">
            <label for="resource-code">资源编码 <i>*</i></label>
            <LxInput
              id="resource-code"
              v-model="form.resourceCode"
              :aria-describedby="errors.resourceCode ? 'resource-code-error' : 'resource-code-hint'"
              :invalid="Boolean(errors.resourceCode)"
              autocomplete="off"
              placeholder="如 system:tenant:list"
              @blur="validateField('resourceCode')"
              @update:model-value="clearError('resourceCode')"
            />
            <p v-if="errors.resourceCode" id="resource-code-error" class="resource-field__error">
              {{ errors.resourceCode }}
            </p>
            <p v-else id="resource-code-hint" class="resource-field__hint">
              小写字母开头，可含数字、冒号、下划线、中划线，2~128 字符。
            </p>
          </div>
        </div>
      </section>

      <section class="resource-form__section">
        <h3 class="resource-form__section-title">类型配置</h3>
        <div class="resource-form__grid">
          <div v-if="showPerms" class="resource-field">
            <label for="resource-perms"> 权限标识 <i v-if="permsRequired">*</i> </label>
            <LxInput
              id="resource-perms"
              v-model="form.perms"
              :aria-describedby="errors.perms ? 'resource-perms-error' : undefined"
              :invalid="Boolean(errors.perms)"
              autocomplete="off"
              placeholder="如 system:tenant:list"
              @blur="validateField('perms')"
              @update:model-value="clearError('perms')"
            />
            <p class="resource-field__hint">
              {{
                form.resourceType === 'MENU'
                  ? '留空不额外要求权限标识，导航仍受可见性、模块和租户权限池限制。'
                  : '按钮与接口共用同一个权限标识。'
              }}
            </p>
            <p v-if="errors.perms" id="resource-perms-error" class="resource-field__error">
              {{ errors.perms }}
            </p>
          </div>

          <div v-if="showRoute" class="resource-field">
            <label for="resource-route"> 路由路径 <i v-if="routeRequired">*</i> </label>
            <LxInput
              id="resource-route"
              v-model="form.routePath"
              :aria-describedby="errors.routePath ? 'resource-route-error' : undefined"
              :invalid="Boolean(errors.routePath)"
              autocomplete="off"
              placeholder="如 /system/tenant"
              @blur="validateField('routePath')"
              @update:model-value="clearError('routePath')"
            />
            <p v-if="errors.routePath" id="resource-route-error" class="resource-field__error">
              {{ errors.routePath }}
            </p>
          </div>

          <div v-if="showComponent" class="resource-field">
            <label for="resource-component">组件路径 <i v-if="routeRequired">*</i></label>
            <LxInput
              id="resource-component"
              v-model="form.component"
              :aria-describedby="errors.component ? 'resource-component-error' : undefined"
              :invalid="Boolean(errors.component)"
              autocomplete="off"
              placeholder="如 system/tenant/index"
              @blur="validateField('component')"
              @update:model-value="clearError('component')"
            />
            <p v-if="errors.component" id="resource-component-error" class="resource-field__error">
              {{ errors.component }}
            </p>
            <p v-if="!form.visible" class="resource-field__hint">
              仅作授权分组时，路由和组件可同时留空。
            </p>
          </div>

          <div v-if="showIcon" class="resource-field">
            <label for="resource-icon">图标</label>
            <LxInput
              id="resource-icon"
              v-model="form.icon"
              :invalid="Boolean(errors.icon)"
              :aria-describedby="errors.icon ? 'resource-icon-error' : undefined"
              autocomplete="off"
              placeholder="如 building / users"
              @blur="validateField('icon')"
              @update:model-value="clearError('icon')"
            />
            <p v-if="errors.icon" id="resource-icon-error" class="resource-field__error">
              {{ errors.icon }}
            </p>
          </div>

          <template v-if="showApi">
            <div class="resource-field">
              <label for="resource-method">HTTP 方法 <i>*</i></label>
              <LxSelect
                id="resource-method"
                v-model="form.httpMethod"
                :aria-describedby="errors.httpMethod ? 'resource-method-error' : undefined"
                :invalid="Boolean(errors.httpMethod)"
                :options="httpMethodOptions"
                label="HTTP 方法"
                @update:model-value="clearError('httpMethod')"
              />
              <p v-if="errors.httpMethod" id="resource-method-error" class="resource-field__error">
                {{ errors.httpMethod }}
              </p>
            </div>
            <div class="resource-field resource-field--full">
              <label for="resource-pattern">API 路径 <i>*</i></label>
              <LxInput
                id="resource-pattern"
                v-model="form.apiPattern"
                :aria-describedby="errors.apiPattern ? 'resource-pattern-error' : undefined"
                :invalid="Boolean(errors.apiPattern)"
                autocomplete="off"
                placeholder="如 /system/tenant/{id}"
                @blur="validateField('apiPattern')"
                @update:model-value="clearError('apiPattern')"
              />
              <p v-if="errors.apiPattern" id="resource-pattern-error" class="resource-field__error">
                {{ errors.apiPattern }}
              </p>
            </div>
          </template>
        </div>
      </section>

      <section class="resource-form__section">
        <h3 class="resource-form__section-title">排序与状态</h3>
        <div class="resource-form__grid">
          <div class="resource-field">
            <label for="resource-sort">排序 <i>*</i></label>
            <LxInputNumber
              id="resource-sort"
              v-model="form.sortNo"
              :aria-describedby="errors.sortNo ? 'resource-sort-error' : undefined"
              :aria-invalid="Boolean(errors.sortNo) || undefined"
              :step="1"
              placeholder="0"
              @blur="validateField('sortNo')"
              @update:model-value="clearError('sortNo')"
            />
            <p class="resource-field__hint">填写非负整数，同级数值越小越靠前。</p>
            <p v-if="errors.sortNo" id="resource-sort-error" class="resource-field__error">
              {{ errors.sortNo }}
            </p>
          </div>

          <div v-if="isEdit" class="resource-field">
            <label for="resource-status">状态</label>
            <LxSelect
              id="resource-status"
              v-model="form.status"
              :options="RESOURCE_STATUS_OPTIONS"
              label="资源状态"
              @update:model-value="clearError('status')"
            />
            <p v-if="errors.status" class="resource-field__error">{{ errors.status }}</p>
          </div>

          <div v-if="showVisible" class="resource-field resource-field--full">
            <div class="resource-form__switch-row">
              <div>
                <span class="resource-form__switch-label">导航可见</span>
                <p class="resource-field__hint">
                  关闭后该节点不进入侧栏导航；其下菜单一并隐藏。新建后默认启用。
                </p>
              </div>
              <LxSwitch v-model="form.visible" label="导航可见" />
            </div>
          </div>
        </div>
      </section>
    </form>

    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :loading="saving" form="resource-form" type="submit" variant="primary">
        {{ isEdit ? '保存修改' : '创建资源' }}
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.resource-form {
  display: grid;
  gap: var(--c-s5);

  &__banner {
    margin: 0;
    padding: var(--c-s3);
    border: 1px solid var(--c-danger-fg);
    border-radius: var(--c-r-sm);
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
    overflow-wrap: anywhere;
  }

  &__summary {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--c-s3);
    padding: var(--c-s4);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-md);
    background: var(--c-sunken);
  }

  &__summary-item {
    display: grid;
    gap: var(--c-s1);
    min-width: 0;

    span {
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }

    strong {
      overflow: hidden;
      color: var(--c-ink-900);
      font-size: var(--c-text-md);
      font-weight: 500;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }

  &__lock-note {
    grid-column: 1 / -1;
    margin: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__mono {
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm) !important;
  }

  &__section {
    display: grid;
    gap: var(--c-s3);
  }

  &__section-title {
    margin: 0;
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    font-weight: 600;
  }

  &__grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--c-s4);
  }

  &__switch-row {
    display: flex;
    padding: var(--c-s3);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
  }

  &__switch-label {
    color: var(--c-ink-700);
    font-size: var(--c-text-sm);
    font-weight: 500;
  }
}

.resource-field {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  align-content: start;
  gap: var(--c-s2);
  min-width: 0;

  label {
    color: var(--c-ink-700);
    font-size: var(--c-text-sm);
    font-weight: 500;
  }

  i {
    color: var(--c-danger-fg);
    font-style: normal;
  }

  &--full {
    grid-column: 1 / -1;
  }

  &__hint {
    margin: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }

  &__error {
    overflow-wrap: anywhere;
    margin: 0;
    color: var(--c-danger-fg);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }
}

.resource-form :deep(.lx-input-number) {
  width: 100%;
  min-width: 0;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  background: var(--c-paper);
  color: var(--c-ink-900);

  &[aria-invalid='true'] {
    border-color: var(--c-danger-fg);
  }
}

@media (max-width: 640px) {
  .resource-form {
    &__summary,
    &__grid {
      grid-template-columns: minmax(0, 1fr);
    }
  }
}
</style>
