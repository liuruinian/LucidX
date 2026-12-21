<script lang="ts" setup>
import { computed } from 'vue';

const props = withDefaults(
  defineProps<{
    status: string;
    label?: string;
  }>(),
  { label: undefined },
);

const tone = computed(() => {
  if (props.status === 'ACTIVE' || props.status === 'SUCCESS') return 'success';
  if (props.status === 'EXPIRED' || props.status === 'ERROR' || props.status === 'FAILURE')
    return 'danger';
  if (props.status === 'PENDING' || props.status === 'WARNING') return 'warning';
  return 'neutral';
});

const text = computed(() => {
  if (props.label) return props.label;
  const labels: Record<string, string> = {
    ACTIVE: '启用',
    SUCCESS: '成功',
    FAILURE: '失败',
    DISABLED: '停用',
    LOCKED: '锁定',
    EXPIRED: '过期',
    PENDING: '待处理',
    WARNING: '警告',
    ERROR: '异常',
  };
  return labels[props.status] ?? props.status;
});
</script>

<template>
  <span :data-tone="tone" class="lx-status-tag">
    <i aria-hidden="true" />
    {{ text }}
  </span>
</template>

<style scoped>
.lx-status-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  gap: 5px;
  border-radius: 4px;
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.lx-status-tag i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.lx-status-tag[data-tone='success'] {
  background: var(--c-success-bg);
  color: var(--c-success-fg);
}

.lx-status-tag[data-tone='warning'] {
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}

.lx-status-tag[data-tone='danger'] {
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
}
</style>
