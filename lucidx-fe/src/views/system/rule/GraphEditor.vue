<script lang="ts" setup>
import { computed, ref } from 'vue';

import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';

import { describeGraph, newNode, parseGraph } from './graph';

defineOptions({ name: 'GraphEditor' });

const emit = defineEmits<{ publish: [name: string, source: string]; trial: [source: string] }>();
const props = defineProps<{ canExecute: boolean }>();

const fields = { amount: '金额', score: '评分', quantity: '数量' };
const operators = ['>=', '>', '<=', '<', '==', '!='];
const initial = [
  'start IF amount >= 1000 THEN hold ELSE pass',
  'hold RETURN 复核',
  'pass RETURN 放行',
];
const name = ref('');
const nodes = ref(parseGraph(initial.join('\n')));
const text = ref('');
const editing = ref(false);
const error = ref('');
let sequence = 0;

const source = computed(() => describeGraph(nodes.value));

function add() {
  let id: string;
  do {
    sequence += 1;
    id = `node_${sequence}`;
  } while (nodes.value.some((node) => node.id === id));

  nodes.value.push(newNode(id));
}

function edit() {
  error.value = '';
  text.value = source.value;
  editing.value = true;
}

function check(action: 'apply' | 'trial' | 'publish') {
  error.value = '';
  try {
    const parsed = parseGraph(editing.value ? text.value : source.value);
    if (action === 'apply') {
      nodes.value = parsed;
      editing.value = false;
    } else if (action === 'trial') {
      emit('trial', describeGraph(parsed));
    } else {
      emit('publish', name.value.trim(), describeGraph(parsed));
    }
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '规则语法无效';
  }
}
</script>

<template>
  <section class="panel">
    <h2>编排决策节点</h2>
    <div class="fields">
      <label>规则名称<LxInput v-model="name" maxlength="60" /></label>
      <LxButton v-if="!editing" :disabled="nodes.length >= 32" @click="add">添加节点</LxButton>
      <LxButton v-if="!editing" @click="edit">编辑 DSL</LxButton>
      <template v-else>
        <LxButton variant="primary" @click="check('apply')">应用到节点</LxButton>
        <LxButton @click="editing = false">放弃文本修改</LxButton>
      </template>
    </div>
    <p>从 start 开始，按条件选择下一节点，直到返回结果。最多 32 个节点，不允许循环。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <textarea
      v-if="editing"
      v-model="text"
      aria-label="规则文本"
      class="editor"
      maxlength="4096"
      rows="8"
      spellcheck="false"
    />
    <template v-else>
      <div v-for="(node, index) in nodes" :key="index" class="fields decision">
        <label>
          节点标识
          <LxInput v-model="node.id" :disabled="node.id === 'start'" maxlength="24" />
        </label>
        <label
          >操作
          <select v-model="node.kind">
            <option value="IF">条件</option>
            <option value="RETURN">返回</option>
          </select>
        </label>
        <template v-if="node.kind === 'IF'">
          <label
            >输入
            <select v-model="node.field">
              <option v-for="(label, field) in fields" :key="field" :value="field">
                {{ label }}
              </option>
            </select>
          </label>
          <label
            >比较
            <select v-model="node.operator">
              <option v-for="op in operators" :key="op">{{ op }}</option>
            </select>
          </label>
          <label
            >阈值
            <LxInput
              v-model="node.value"
              :aria-label="`${node.id} 阈值`"
              inputmode="decimal"
              maxlength="18"
            />
          </label>
          <label v-for="key in ['yes', 'no'] as const" :key="key">
            {{ key === 'yes' ? '满足时去往' : '否则去往' }}
            <select v-model="node[key]">
              <option disabled value="">选择节点</option>
              <option
                v-for="(other, i) in nodes"
                :key="i"
                :disabled="index === i"
                :value="other.id"
              >
                {{ other.id }}
              </option>
            </select>
          </label>
        </template>
        <label v-else>返回标签<LxInput v-model="node.result" maxlength="32" /></label>
        <LxButton
          v-if="node.id !== 'start'"
          size="sm"
          variant="ghost"
          @click="nodes.splice(index, 1)"
          >移除</LxButton
        >
      </div>
      <pre aria-label="DSL 预览" class="editor">{{ source }}</pre>
    </template>
    <div class="actions">
      <LxButton v-if="props.canExecute" @click="check('trial')">试算草稿</LxButton>
      <LxButton :disabled="!name.trim()" variant="primary" @click="check('publish')"
        >发布规则</LxButton
      >
    </div>
  </section>
</template>

<style lang="scss" scoped>
.extension-page .decision {
  padding-bottom: var(--c-s3);
  border-bottom: 1px solid var(--c-line);

  > label {
    flex: 1 1 6rem;
  }
}
</style>
