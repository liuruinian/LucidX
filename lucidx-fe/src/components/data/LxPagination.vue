<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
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
    <span class="lx-pagination__total"
      >共 <strong>{{ total }}</strong> 条记录</span
    >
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
        :disabled="disabled || page <= 1"
        aria-label="上一页"
        @click="changePage(page - 1)"
      >
        上一页
      </LxButton>
      <span class="lx-pagination__page">{{ page }} / {{ pages }}</span>
      <LxButton
        variant="ghost"
        :disabled="disabled || page >= pages"
        aria-label="下一页"
        @click="changePage(page + 1)"
      >
        下一页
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
  padding: var(--c-s3) var(--c-s5);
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

  &__size {
    width: 120px;
  }

  &__page {
    min-width: 64px;
    color: var(--c-ink-700);
    font-family: var(--c-font-mono);
    text-align: center;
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
    padding: var(--c-s3);
  }

  .lx-pagination__controls {
    width: 100%;
  }
}
</style>
