<script lang="ts" setup>
import { onMounted, ref, watch } from 'vue';

import { evaluateRule, loadRules, publishRule, trialRule } from '@/api/extensions';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { toast } from '@/composables/useToast';
import { useAuthStore } from '@/stores/auth';
import type { PublishedRule, RuleInputs, RuleOutcome } from '@/types/extensions';

import ExtensionPage from '../ExtensionPage.vue';
import { useExtensionAction } from '../useExtensionAction';
import GraphEditor from './GraphEditor.vue';

defineOptions({ name: 'RuleView' });

const auth = useAuthStore();
const { busy, error, run } = useExtensionAction();
const rules = ref<PublishedRule[]>([]);
const inputs = ref<RuleInputs>({ amount: '1000', quantity: '1', score: '0' });
const result = ref<RuleOutcome>();
const origin = ref('');
const revision = ref(0);

watch(
  inputs,
  () => {
    result.value = undefined;
  },
  { deep: true },
);

async function refresh() {
  rules.value = await loadRules();
}

function publish(name: string, source: string) {
  return run(async () => {
    await publishRule(name, source);
    result.value = undefined;
    revision.value += 1;
    toast('规则已发布', { type: 'success' });
    await refresh();
  });
}

function execute(name: string, query: () => Promise<RuleOutcome>) {
  return run(async () => {
    result.value = undefined;
    result.value = await query();
    origin.value = name;
  });
}

function trial(source: string) {
  return execute('草稿试算', () => trialRule(source, inputs.value));
}

function evaluate(rule: PublishedRule) {
  return execute(rule.name, () => evaluateRule(rule.id, inputs.value));
}

onMounted(() => run(refresh));
</script>

<template>
  <ExtensionPage
    :busy="busy"
    :error="error"
    subtitle="输入金额、数量与评分，对照草稿和已发布规则的命中路径。"
    title="规则编排"
    @refresh="run(refresh)"
  >
    <section v-perm="'system:rule:execute'" class="panel">
      <h2>试算参数</h2>
      <div class="fields">
        <label
          >试算金额<LxInput v-model="inputs.amount" inputmode="decimal" maxlength="18"
        /></label>
        <label
          >试算数量<LxInput v-model="inputs.quantity" inputmode="decimal" maxlength="18"
        /></label>
        <label>试算评分<LxInput v-model="inputs.score" inputmode="decimal" maxlength="18" /></label>
      </div>
      <div v-if="result" aria-label="执行结果" class="summary" role="status">
        <strong>{{ origin }} · {{ result.result }}</strong>
        <div>{{ result.path.join(' → ') }}</div>
      </div>
    </section>
    <GraphEditor
      v-if="auth.hasPermission('system:rule:design')"
      :key="revision"
      :can-execute="auth.hasPermission('system:rule:execute')"
      @publish="publish"
      @trial="trial"
    />
    <section class="panel">
      <h2>已发布的规则</h2>
      <p v-if="!rules.length && !busy">暂无规则</p>
      <div v-for="rule in rules" :key="rule.id" class="entry">
        <details>
          <summary>{{ rule.name }}</summary>
          <pre class="editor">{{ rule.source }}</pre>
        </details>
        <LxButton v-perm="'system:rule:execute'" @click="evaluate(rule)">执行已发布规则</LxButton>
      </div>
    </section>
  </ExtensionPage>
</template>

<style lang="scss" scoped>
details {
  min-width: 0;
}

summary {
  padding-block: var(--c-s2);
  cursor: pointer;
}
</style>
