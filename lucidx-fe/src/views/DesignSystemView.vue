<script setup lang="ts">
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
</script>

<template>
  <div class="design-view">
    <LxPageHeader title="设计系统" subtitle="两阶 Design Token 与明暗主题预览。" />
    <section class="token-preview">
      <article class="token-card token-card--brand">
        <span class="token-card__label">Brand</span>
        <strong>--c-brand-500</strong>
        <p>品牌动作与选中态</p>
      </article>
      <article class="token-card">
        <span class="token-card__label">Surface</span>
        <strong>--c-paper</strong>
        <p>卡片、弹窗与面板</p>
      </article>
      <article class="token-card token-card--sunken">
        <span class="token-card__label">Status</span>
        <div class="status-list">
          <span class="status-item"><i class="status-dot status-dot--success" />成功</span>
          <span class="status-item"><i class="status-dot status-dot--warning" />警告</span>
          <span class="status-item"><i class="status-dot status-dot--danger" />危险</span>
        </div>
      </article>
    </section>
  </div>
</template>

<style scoped lang="scss">
.design-view {
  display: grid;
  gap: var(--c-s4);
}

.token-preview {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--c-s4);
}

.token-card {
  min-height: 168px;
  padding: var(--c-s6);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-lg);
  background: var(--c-paper);
  box-shadow: var(--c-e1);

  &--brand {
    border-color: var(--c-brand-600);
    background: var(--c-brand-500);
    color: var(--c-on-brand);
  }

  &--sunken {
    background: var(--c-sunken);
  }
}

.token-card__label {
  display: block;
  margin-bottom: var(--c-s3);
  font-size: var(--c-text-xs);
  opacity: 0.72;
  text-transform: uppercase;
}

.token-card strong {
  font-family: var(--c-font-mono);
  font-size: var(--c-text-lg);
}

.token-card p {
  margin: var(--c-s3) 0 0;
  font-size: var(--c-text-sm);
  opacity: 0.76;
}

.status-list {
  display: grid;
  gap: var(--c-s3);
  margin-top: var(--c-s4);
}

.status-item {
  display: flex;
  gap: var(--c-s2);
  align-items: center;
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--c-r-pill);
}

.status-dot--success {
  background: var(--c-success-fg);
}

.status-dot--warning {
  background: var(--c-warning-fg);
}

.status-dot--danger {
  background: var(--c-danger-fg);
}
</style>
