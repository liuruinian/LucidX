<script lang="ts" setup>
import { computed, ref, watch } from 'vue';
import LxIcon from './LxIcon.vue';
import LxInput from './LxInput.vue';
import {
  SelectContent,
  SelectIcon,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectPortal,
  SelectRoot,
  SelectTrigger,
  SelectViewport,
} from 'reka-ui';

export interface LxSelectOption {
  value: string;
  label: string;
  disabled?: boolean;
}

const props = withDefaults(
  defineProps<{
    label?: string;
    options: LxSelectOption[];
    placeholder?: string;
    disabled?: boolean;
    filterable?: boolean;
    invalid?: boolean;
  }>(),
  {
    label: undefined,
    placeholder: '请选择',
    disabled: false,
    filterable: false,
    invalid: false,
  },
);

const model = defineModel<string>({ default: '' });
const open = ref(false);
const keyword = ref('');
const EMPTY = '__lx_empty__';

const items = computed(() =>
  props.options.map((option) => (option.value === '' ? { ...option, value: EMPTY } : option)),
);

const rootValue = computed({
  get: () => (model.value === '' ? EMPTY : model.value),
  set: (value: string) => {
    model.value = value === EMPTY ? '' : value;
  },
});

const selectedLabel = computed(
  () => props.options.find((option) => option.value === model.value)?.label,
);

const filteredItems = computed(() => {
  if (!props.filterable) return items.value;
  const normalized = keyword.value.trim().toLowerCase();
  if (!normalized) return items.value;
  return items.value.filter((option) => option.label.toLowerCase().includes(normalized));
});

watch(open, (value) => {
  if (!value) keyword.value = '';
});

function handleSearchKey(event: KeyboardEvent) {
  if (event.key === 'Escape' || event.key === 'Tab') return;
  // 文本输入不应触发 Select 的首字母跳转或空格选中。
  event.stopPropagation();
  if (event.isComposing || !['Enter', 'ArrowDown', 'ArrowUp'].includes(event.key)) return;
  event.preventDefault();
  const enabled = filteredItems.value.filter((item) => !item.disabled);
  if (event.key === 'Enter' && enabled.length === 1) {
    rootValue.value = enabled[0].value;
    open.value = false;
    return;
  }
  const list = (event.currentTarget as HTMLElement).closest('.lx-select-content');
  const choices = list?.querySelectorAll<HTMLElement>(
    '[role="option"]:not([aria-disabled="true"])',
  );
  if (choices?.length) choices[event.key === 'ArrowUp' ? choices.length - 1 : 0].focus();
}

defineOptions({ name: 'LxSelect', inheritAttrs: false });
</script>

<template>
  <SelectRoot v-model="rootValue" v-model:open="open" :disabled="disabled">
    <SelectTrigger
      :aria-invalid="invalid || undefined"
      :aria-label="label || '选择'"
      :class="{ 'is-invalid': invalid }"
      class="lx-select-trigger"
      v-bind="$attrs"
    >
      <span :class="{ 'is-placeholder': !selectedLabel }" class="lx-select__value">
        {{ selectedLabel || placeholder }}
      </span>
      <SelectIcon aria-hidden="true" class="lx-select__icon">
        <span class="lx-select__chevron" />
      </SelectIcon>
    </SelectTrigger>
    <SelectPortal>
      <SelectContent
        :collision-padding="12"
        :side-offset="6"
        class="lx-select-content"
        position="popper"
      >
        <div v-if="filterable" class="lx-select__search">
          <LxInput
            v-model="keyword"
            :disabled="disabled"
            aria-label="搜索选项"
            placeholder="搜索选项…"
            type="text"
            @keydown="handleSearchKey"
          />
        </div>
        <SelectViewport>
          <SelectItem
            v-for="option in filteredItems"
            :key="option.value"
            :disabled="option.disabled"
            :value="option.value"
            class="lx-select__option"
          >
            <SelectItemText>{{ option.label }}</SelectItemText>
            <SelectItemIndicator class="lx-select__check">
              <LxIcon :size="14" name="check" />
            </SelectItemIndicator>
          </SelectItem>
          <div v-if="filterable && filteredItems.length === 0" class="lx-select__empty">
            无匹配选项
          </div>
        </SelectViewport>
      </SelectContent>
    </SelectPortal>
  </SelectRoot>
</template>

<style lang="scss">
.lx-select-trigger {
  display: flex;
  width: 100%;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  outline: none;
  background: var(--c-paper);
  color: var(--c-ink-900);
  font-size: var(--c-text-lg);
  text-align: left;
  cursor: pointer;

  &:focus-visible {
    border-color: var(--c-brand-500);
    box-shadow: var(--c-focus-ring);
  }

  &:hover:not(:disabled) {
    border-color: var(--c-ink-400);
  }

  &:disabled {
    background: var(--c-sunken);
    color: var(--c-ink-400);
    cursor: not-allowed;
  }

  &.is-invalid {
    border-color: var(--c-danger-fg);
  }
}

.lx-select__value {
  overflow: hidden;
  flex: 1;
  text-overflow: ellipsis;
  white-space: nowrap;

  &.is-placeholder {
    color: var(--c-ink-400);
  }
}

.lx-select__chevron {
  display: block;
  width: 7px;
  height: 7px;
  border-right: 1.5px solid currentColor;
  border-bottom: 1.5px solid currentColor;
  transform: translateY(-2px) rotate(45deg);
}

.lx-select-content {
  z-index: var(--c-z-popover);
  min-width: var(--reka-select-trigger-width);
  max-width: calc(100dvw - var(--c-s6));
  overflow-wrap: anywhere;
  max-height: min(300px, var(--reka-select-content-available-height));
  padding: var(--c-s1);
  overflow: auto;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
  box-shadow: var(--c-e2);
}

.lx-select__search {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: var(--c-s1);
  margin: calc(var(--c-s1) * -1) calc(var(--c-s1) * -1) var(--c-s1);
  border-bottom: 1px solid var(--c-line);
  background: var(--c-paper);
}

.lx-select__option {
  display: flex;
  min-height: var(--c-h-control);
  padding: var(--c-s2) var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s6);
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-md);
  cursor: pointer;
  user-select: none;

  &[data-highlighted] {
    outline: none;
    background: var(--c-hover);
    color: var(--c-ink-900);
  }

  &[data-disabled] {
    color: var(--c-ink-400);
    cursor: not-allowed;
  }
}

.lx-select__check {
  color: var(--c-brand-600);
}

.lx-select__empty {
  padding: var(--c-s3);
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  text-align: center;
}
</style>
