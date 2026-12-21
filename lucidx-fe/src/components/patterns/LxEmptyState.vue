<script lang="ts" setup>
import { computed } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';

const props = withDefaults(
  defineProps<{
    mode?: 'empty' | 'error' | 'forbidden' | 'loading';
    title?: string;
    description?: string;
    actionText?: string;
    compact?: boolean;
  }>(),
  {
    mode: 'empty',
    title: undefined,
    description: undefined,
    actionText: undefined,
    compact: false,
  },
);

const emit = defineEmits<{ action: []; retry: [] }>();

const heading = computed(
  () =>
    props.title ??
    {
      empty: '',
      error: '加载失败',
      forbidden: '没有访问权限',
      loading: '加载中',
    }[props.mode],
);

const detail = computed(
  () =>
    props.description ??
    {
      empty: '当前筛选条件下没有记录，试试调整条件或新建一条。',
      error: '请检查网络或稍后重试；持续失败请联系管理员。',
      forbidden: '当前账号无权访问该资源，请联系管理员开通权限。',
      loading: '',
    }[props.mode],
);

defineOptions({ name: 'LxEmptyState' });
</script>

<template>
  <div :data-compact="compact || undefined" :data-mode="mode" class="lx-empty-state">
    <template v-if="mode === 'loading'">
      <div aria-hidden="true" class="lx-empty-state__skeleton">
        <span v-for="index in 5" :key="index" />
      </div>
      <p class="lx-empty-state__sr-only">加载中</p>
    </template>
    <template v-else>
      <span aria-hidden="true" class="lx-empty-state__icon" />
      <p v-if="heading" class="lx-empty-state__title">{{ heading }}</p>
      <p v-if="detail" class="lx-empty-state__detail">{{ detail }}</p>
      <LxButton v-if="mode === 'error'" size="sm" @click="emit('retry')">重试</LxButton>
      <LxButton v-else-if="actionText" size="sm" variant="primary" @click="emit('action')">
        {{ actionText }}
      </LxButton>
    </template>
  </div>
</template>

<style lang="scss" scoped>
.lx-empty-state {
  display: flex;
  padding: var(--c-s12) var(--c-s6);
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--c-s2);
  text-align: center;

  &[data-compact] {
    padding: var(--c-s8) var(--c-s4);
  }

  &__icon {
    width: 28px;
    height: 28px;
    margin-bottom: var(--c-s1);
    border: 2px solid var(--c-ink-400);
    border-radius: var(--c-r-sm);
    opacity: 0.7;
  }

  &__title {
    margin: 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-lg);
    font-weight: 600;
  }

  &__detail {
    max-width: 420px;
    margin: 0 0 var(--c-s2);
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
    line-height: var(--c-lh-snug);
  }

  &__skeleton {
    display: grid;
    width: 100%;
    gap: var(--c-s2);

    span {
      height: 32px;
      border-radius: var(--c-r-sm);
      background: var(--c-sunken);
    }

    span:nth-child(2),
    span:nth-child(4) {
      width: 92%;
    }

    span:nth-child(3) {
      width: 78%;
    }
  }

  &__sr-only {
    position: absolute;
    width: 1px;
    height: 1px;
    padding: 0;
    overflow: hidden;
    clip: rect(0, 0, 0, 0);
    white-space: nowrap;
    border: 0;
  }
}
</style>
