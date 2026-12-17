<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxSelect from '@/components/ui/LxSelect.vue';

const props = withDefaults(
  defineProps<{
    total: number | string;
    sizes?: number[];
    disabled?: boolean;
  }>(),
  {
    sizes: () => [10, 20, 50, 100],
    disabled: false,
  },
);

const page = defineModel<number>('page', { default: 1 });
const size = defineModel<number>('size', { default: 10 });
const emit = defineEmits<{ change: [value: { page: number; size: number }] }>();

const totalNumber = computed(() => Math.max(0, Number(props.total) || 0));
const pages = computed(() => Math.max(1, Math.ceil(totalNumber.value / size.value)));
const rangeStart = computed(() =>
  totalNumber.value === 0 ? 0 : (page.value - 1) * size.value + 1,
);
const rangeEnd = computed(() => Math.min(totalNumber.value, page.value * size.value));
const visiblePages = computed(() => {
  if (pages.value <= 5) return Array.from({ length: pages.value }, (_, index) => index + 1);
  return Array.from(
    new Set(
      [1, page.value - 1, page.value, page.value + 1, pages.value].filter(
        (value) => value >= 1 && value <= pages.value,
      ),
    ),
  ).sort((a, b) => a - b);
});
const jump = ref(String(page.value));

watch(page, (value) => {
  jump.value = String(value);
});

function changePage(value: number) {
  if (props.disabled || value < 1 || value > pages.value || value === page.value) return;
  page.value = value;
  emit('change', { page: value, size: size.value });
}

function changeSize(value: string) {
  const next = Number(value);
  if (props.disabled || !props.sizes.includes(next) || next === size.value) return;
  size.value = next;
  page.value = 1;
  emit('change', { page: 1, size: next });
}

function jumpToPage() {
  const value = Number(jump.value);
  if (Number.isInteger(value)) changePage(Math.min(pages.value, Math.max(1, value)));
  jump.value = String(page.value);
}

defineOptions({ name: 'LxPagination' });
</script>

<template>
  <nav class="lx-pagination" aria-label="分页">
    <span class="lx-pagination__total">
      显示 <strong>{{ rangeStart }}–{{ rangeEnd }}</strong
      >，共 <strong>{{ total }}</strong> 条记录
    </span>
    <div class="lx-pagination__controls">
      <LxSelect
        class="lx-pagination__size"
        label="每页条数"
        :model-value="String(size)"
        :options="sizes.map((value) => ({ value: String(value), label: `${value} 条 / 页` }))"
        :disabled="disabled"
        @update:model-value="changeSize"
      />
      <LxButton
        variant="ghost"
        icon-only
        :disabled="disabled || page <= 1"
        aria-label="上一页"
        @click="changePage(page - 1)"
      >
        <LxIcon name="chevronLeft" :size="15" />
      </LxButton>
      <span class="lx-pagination__page lx-pagination__page--summary">{{ page }} / {{ pages }}</span>
      <button
        v-for="item in visiblePages"
        :key="item"
        type="button"
        class="lx-pagination__number"
        :class="{ 'is-active': item === page }"
        :aria-label="`第 ${item} 页`"
        :aria-current="item === page ? 'page' : undefined"
        :disabled="disabled"
        @click="changePage(item)"
      >
        {{ item }}
      </button>
      <LxButton
        variant="ghost"
        icon-only
        :disabled="disabled || page >= pages"
        aria-label="下一页"
        @click="changePage(page + 1)"
      >
        <LxIcon name="chevronRight" :size="15" />
      </LxButton>
      <form class="lx-pagination__jump" @submit.prevent="jumpToPage">
        <LxInput
          v-model="jump"
          type="number"
          :disabled="disabled"
          aria-label="跳转页码"
          @keyup.enter="jumpToPage"
        />
        <LxButton type="submit" variant="ghost" :disabled="disabled">前往</LxButton>
      </form>
    </div>
  </nav>
</template>

<style scoped lang="scss">
.lx-pagination {
  display: flex;
  padding: var(--c-s4) 0 0;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  &__total strong {
    color: var(--c-ink-900);
    font-variant-numeric: tabular-nums;
  }

  &__controls {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s2);
  }

  :deep(.lx-pagination__size) {
    width: 120px;
  }

  &__page--summary {
    position: absolute;
    width: 1px;
    height: 1px;
    padding: 0;
    overflow: hidden;
    clip: rect(0, 0, 0, 0);
    white-space: nowrap;
  }

  &__number {
    display: grid;
    min-width: 28px;
    height: 28px;
    padding: 0 7px;
    place-items: center;
    border: 1px solid transparent;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
    cursor: pointer;

    &:hover:not(:disabled) {
      background: var(--c-hover);
      color: var(--c-ink-900);
    }

    &.is-active {
      border-color: var(--c-primary-bg);
      background: var(--c-primary-bg);
      color: var(--c-on-primary);
    }

    &:disabled {
      cursor: not-allowed;
      opacity: 0.5;
    }
  }

  &__jump {
    display: flex;
    align-items: center;
    gap: var(--c-s1);

    :deep(.lx-input) {
      width: 64px;
    }
  }
}

@media (max-width: 767px) {
  .lx-pagination {
    align-items: stretch;
  }

  .lx-pagination__controls {
    width: 100%;
    justify-content: flex-end;
  }

  .lx-pagination__page--summary {
    position: static;
    width: auto;
    height: auto;
    overflow: visible;
    clip: auto;
    color: var(--c-ink-600);
    font-variant-numeric: tabular-nums;
  }

  .lx-pagination__number,
  .lx-pagination__jump {
    display: none;
  }
}
</style>
