<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { getPublicAgent } from '@/api/ai';
import { readAiStream } from '@/utils/aiStream';
import type { AiAgentPublicInfo } from '@/types/ai';

const route = useRoute();
const uuid = computed(() => String(route.params.uuid || ''));
const agent = ref<AiAgentPublicInfo | null>(null);
const prompt = ref('');
const answer = ref('');
const loading = ref(false);
const error = ref('');
let controller: AbortController | null = null;

async function loadAgent() {
  try {
    agent.value = await getPublicAgent(uuid.value);
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '公开 Agent 暂不可用';
  }
}

async function send() {
  if (!prompt.value.trim() || loading.value) return;
  controller?.abort();
  controller = new AbortController();
  loading.value = true;
  error.value = '';
  answer.value = '';
  try {
    const response = await fetch('/ai-public/chat/send', {
      method: 'POST',
      credentials: 'omit',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
      body: JSON.stringify({ agentUuid: uuid.value, content: prompt.value }),
      signal: controller.signal,
    });
    for await (const event of readAiStream(response)) {
      if (event.event === 'content.delta') {
        try {
          answer.value += JSON.parse(event.data).delta ?? '';
        } catch {
          answer.value += event.data;
        }
      }
      if (event.event === 'done') loading.value = false;
    }
  } catch (cause) {
    if (!(cause instanceof DOMException && cause.name === 'AbortError')) {
      error.value = cause instanceof Error ? cause.message : '对话暂时失败';
    }
  } finally {
    loading.value = false;
  }
}

onMounted(loadAgent);
</script>

<template>
  <main class="public-chat">
    <header class="public-chat__header">
      <p class="public-chat__eyebrow">LucidX AI</p>
      <h1>{{ agent?.name || '公开 Agent' }}</h1>
      <p>{{ agent?.description || '这是一个公开的 AI 对话入口。' }}</p>
    </header>
    <section class="public-chat__panel" aria-live="polite">
      <p v-if="error" class="public-chat__error" role="alert">{{ error }}</p>
      <div class="public-chat__answer">{{ answer || '输入问题后开始对话。' }}</div>
      <form class="public-chat__form" @submit.prevent="send">
        <label class="sr-only" for="ai-prompt">消息</label>
        <textarea
          id="ai-prompt"
          v-model="prompt"
          :disabled="loading"
          rows="3"
          placeholder="输入消息"
        />
        <button :disabled="loading || !prompt.trim()" type="submit">
          {{ loading ? '生成中…' : '发送' }}
        </button>
      </form>
    </section>
  </main>
</template>

<style lang="scss" scoped>
.public-chat {
  display: grid;
  min-height: 100vh;
  padding: clamp(var(--c-s5), 8vw, var(--c-s10));
  place-items: center;
  background: var(--c-canvas);
  color: var(--c-ink-900);

  &__header,
  &__panel {
    width: min(100%, 760px);
  }
  &__header {
    margin-bottom: var(--c-s5);
  }
  &__eyebrow {
    color: var(--c-brand-700);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
  }
  h1 {
    margin: 0;
    font-size: clamp(var(--c-text-2xl), 5vw, var(--c-text-4xl));
  }
  &__header p:last-child {
    color: var(--c-ink-600);
  }
  &__panel {
    padding: var(--c-s6);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-md);
    background: var(--c-paper);
  }
  &__answer {
    min-height: 220px;
    white-space: pre-wrap;
  }
  &__form {
    display: grid;
    grid-template-columns: 1fr auto;
    gap: var(--c-s3);
  }
  textarea {
    resize: vertical;
    padding: var(--c-s3);
    border: 1px solid var(--c-control-border);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
    color: var(--c-ink-900);
    font: inherit;
  }
  button {
    align-self: end;
    min-height: 42px;
    padding: 0 var(--c-s5);
    border: 0;
    border-radius: var(--c-r-sm);
    background: var(--c-primary-bg);
    color: var(--c-on-primary);
    cursor: pointer;
  }
  button:disabled {
    cursor: not-allowed;
    opacity: 0.5;
  }
  &__error {
    color: var(--c-danger-fg);
  }
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
}
@media (max-width: 600px) {
  .public-chat__form {
    grid-template-columns: 1fr;
  }
}
</style>
