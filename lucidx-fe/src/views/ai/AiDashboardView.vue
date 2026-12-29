<script lang="ts" setup>
import { onMounted, ref } from 'vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxButton from '@/components/ui/LxButton.vue';
import { getAiSuppliers } from '@/api/ai';
import type { AiSupplier } from '@/types/ai';

const suppliers = ref<AiSupplier[]>([]);
const loading = ref(false);
const error = ref('');

async function load() {
  loading.value = true;
  error.value = '';
  try {
    suppliers.value = await getAiSuppliers();
  } catch {
    error.value = 'AI 服务暂时无法访问，请检查服务开关和权限。';
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="ai-dashboard">
    <LxPageHeader subtitle="管理供应商、模型与 Agent 运行资源。" title="AI 工作台">
      <template #actions>
        <LxButton :loading="loading" size="sm" variant="secondary" @click="load">刷新</LxButton>
      </template>
    </LxPageHeader>
    <section class="ai-dashboard__panel" aria-labelledby="supplier-title">
      <div class="ai-dashboard__heading">
        <div>
          <h2 id="supplier-title">模型供应商</h2>
          <p>密钥只返回脱敏后缀，服务端按租户隔离。</p>
        </div>
        <span class="ai-dashboard__count">{{ suppliers.length }} 个</span>
      </div>
      <p v-if="error" class="ai-dashboard__error" role="alert">{{ error }}</p>
      <div v-else-if="!suppliers.length && !loading" class="ai-dashboard__empty">
        尚未配置供应商。启用 AI 服务并授予供应商管理权限后即可创建。
      </div>
      <ul v-else class="ai-dashboard__list">
        <li v-for="supplier in suppliers" :key="supplier.id">
          <strong>{{ supplier.name }}</strong>
          <span>{{ supplier.baseUrl }}</span>
          <code>{{ supplier.keySuffix }}</code>
          <em>{{ supplier.enabled ? '启用' : '停用' }}</em>
        </li>
      </ul>
    </section>
  </div>
</template>

<style lang="scss" scoped>
.ai-dashboard {
  display: grid;
  gap: var(--c-s6);

  &__panel {
    padding: var(--c-s6);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-md);
    background: var(--c-paper);
  }

  &__heading {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
    padding-bottom: var(--c-s4);

    h2 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-xl);
    }
    p {
      margin: var(--c-s1) 0 0;
      color: var(--c-ink-500);
    }
  }

  &__count,
  &__empty,
  &__error {
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
  }
  &__error {
    color: var(--c-danger-fg);
  }
  &__list {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }
  &__list li {
    display: grid;
    padding: var(--c-s4) 0;
    grid-template-columns: minmax(120px, 1fr) minmax(160px, 2fr) auto auto;
    align-items: center;
    gap: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }
  &__list span {
    overflow: hidden;
    color: var(--c-ink-600);
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  &__list code {
    color: var(--c-ink-500);
    font-family: var(--c-font-mono);
  }
  &__list em {
    color: var(--c-success-fg);
    font-style: normal;
  }
}

@media (max-width: 720px) {
  .ai-dashboard__list li {
    grid-template-columns: 1fr auto;
  }
  .ai-dashboard__list span {
    grid-column: 1 / -1;
  }
}
</style>
