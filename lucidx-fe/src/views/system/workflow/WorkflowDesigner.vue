<script lang="ts" setup>
import { onMounted, ref } from 'vue';

import { getUserPage } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect, { type LxSelectOption } from '@/components/ui/LxSelect.vue';
import { useAuthStore } from '@/stores/auth';
import type { WorkflowDesign } from '@/types/extensions';

import { moveItem, useExtensionAction } from '../useExtensionAction';

defineOptions({ name: 'WorkflowDesigner' });

const emit = defineEmits<{ publish: [design: WorkflowDesign] }>();

const auth = useAuthStore();
const { busy, error, run } = useExtensionAction();
const keyword = ref('');
const reviewers = ref<LxSelectOption[]>([]);
const name = ref('');
let sequence = 1;
const steps = ref([{ key: sequence, name: '', reviewerId: '' }]);

function search() {
  return run(async () => {
    const page = await getUserPage({
      pageNum: 1,
      pageSize: 50,
      filters: {},
      status: 'ACTIVE',
      keyword: keyword.value.trim(),
    });

    const selected = new Set(steps.value.map((step) => step.reviewerId));
    const options = reviewers.value.filter((option) => selected.has(option.value));
    for (const user of page.records) {
      if (user.id !== auth.profile?.userId && !selected.has(user.id)) {
        options.push({
          value: user.id,
          label: `${user.nickname || user.username}（${user.username}）`,
        });
      }
    }
    reviewers.value = options;
  });
}

function add() {
  sequence += 1;
  steps.value.push({ key: sequence, name: '', reviewerId: '' });
}

function publish() {
  const plan = steps.value.map((step) => ({
    name: step.name.trim(),
    reviewerId: step.reviewerId,
  }));
  emit('publish', { name: name.value.trim(), steps: plan });
}

onMounted(search);
</script>

<template>
  <section class="panel">
    <h2>设计审批流程</h2>
    <p>最多 12 个串行节点，每个节点需指定不同的审批人。任一人驳回即结束申请。</p>
    <div class="fields">
      <label>流程名称<LxInput v-model="name" aria-label="流程名称" maxlength="60" /></label>
      <label>
        查找审批人
        <LxInput v-model="keyword" placeholder="用户名或昵称" @keydown.enter.prevent="search" />
      </label>
      <LxButton :loading="busy" @click="search">查询账号</LxButton>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <ol aria-label="审批顺序" class="steps">
      <li class="end">开始</li>
      <li v-for="(step, index) in steps" :key="step.key" class="fields node">
        <label
          >节点 {{ index + 1 }} 名称
          <LxInput v-model="step.name" :aria-label="`节点 ${index + 1} 名称`" maxlength="60" />
        </label>
        <div class="field">
          审批人
          <LxSelect
            v-model="step.reviewerId"
            :label="`节点 ${index + 1} 审批人`"
            :options="reviewers"
            filterable
          />
        </div>
        <div class="actions">
          <LxButton :disabled="index === 0" size="sm" @click="moveItem(steps, index, -1)"
            >上移</LxButton
          >
          <LxButton
            :disabled="index === steps.length - 1"
            size="sm"
            @click="moveItem(steps, index, 1)"
            >下移</LxButton
          >
          <LxButton
            :disabled="steps.length === 1"
            size="sm"
            variant="ghost"
            @click="steps.splice(index, 1)"
            >移除</LxButton
          >
        </div>
      </li>
      <li class="end">全部通过</li>
    </ol>
    <div class="actions">
      <LxButton :disabled="steps.length >= 12" @click="add">添加审批节点</LxButton>
      <LxButton
        :disabled="!name.trim() || steps.some((step) => !step.name.trim() || !step.reviewerId)"
        variant="primary"
        @click="publish"
      >
        发布流程
      </LxButton>
    </div>
  </section>
</template>

<style lang="scss" scoped>
.steps {
  display: grid;
  gap: var(--c-s4);
  margin: 0;
  padding: 0;
  list-style: none;

  li {
    position: relative;
  }

  li + li::before {
    position: absolute;
    inset: calc(-1 * var(--c-s4)) auto auto var(--c-s5);
    width: 2px;
    height: var(--c-s4);
    background: var(--c-brand-500);
    content: '';
  }
}

.end {
  justify-self: start;
  padding: var(--c-s1) var(--c-s4);
  background: var(--c-brand-50);
  border-radius: var(--c-r-pill);
  color: var(--c-brand-800);
}

.node {
  padding: var(--c-s3);
  border: 1px solid var(--c-line-strong);
  border-radius: var(--c-r-md);
}
</style>
