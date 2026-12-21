<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';

import {
  approveTask,
  loadDiagram,
  loadTasks,
  loadWorkflows,
  publishWorkflow,
  startWorkflow,
} from '@/api/extensions';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { toast } from '@/composables/useToast';
import { saveAttachment } from '@/shared/download';
import { useAuthStore } from '@/stores/auth';
import type { ReviewTask, WorkflowDesign, WorkflowWorkspace } from '@/types/extensions';

import ExtensionPage from '../ExtensionPage.vue';
import { useExtensionAction } from '../useExtensionAction';
import WorkflowDesigner from './WorkflowDesigner.vue';

defineOptions({ name: 'WorkflowView' });

const states = { PENDING: '审批中', APPROVED: '已通过', REJECTED: '已驳回' };

const { busy, error, run } = useExtensionAction();
const auth = useAuthStore();
const workflows = ref<WorkflowWorkspace>({ designs: [], mine: [] });
const tasks = ref<ReviewTask[]>([]);
const selected = ref('');
const title = ref('');
const revision = ref(0);

const canDesign = computed(
  () => auth.hasPermission('system:workflow:design') && auth.hasPermission('system:user:list'),
);

async function refresh() {
  workflows.value = await loadWorkflows();
  const designs = workflows.value.designs;
  if (!designs.some((design) => design.id === selected.value)) {
    selected.value = designs[0]?.id ?? '';
  }
  tasks.value = auth.hasPermission('system:workflow:decide') ? await loadTasks() : [];
}

function publish(design: WorkflowDesign) {
  return run(async () => {
    selected.value = await publishWorkflow(design);
    revision.value += 1;
    toast('审批流程已发布', { type: 'success' });
    await refresh();
  });
}

function diagram(id: string) {
  return run(async () => {
    const xml = await loadDiagram(id);
    const file = new Blob([xml], { type: 'application/xml' });
    saveAttachment(file, `workflow-${id}.bpmn`);
  });
}

function start() {
  return run(async () => {
    await startWorkflow(selected.value, title.value.trim());
    title.value = '';
    toast('申请已提交', { type: 'success' });
    await refresh();
  });
}

function decide(id: string, approve: boolean) {
  return run(async () => {
    await approveTask(id, approve);
    tasks.value = tasks.value.filter((task) => task.id !== id);
    toast('审批已提交', { type: 'success' });
    await refresh();
  });
}

onMounted(() => run(refresh));
</script>

<template>
  <ExtensionPage
    :busy="busy"
    :error="error"
    subtitle="按节点顺序审批，查看分配给自己的待办和本人申请的进度。"
    title="流程审批"
    @refresh="run(refresh)"
  >
    <div class="columns">
      <section v-perm="'system:workflow:decide'" class="panel">
        <h2>我的待办</h2>
        <p v-if="!tasks.length && !busy">暂无待办</p>
        <div v-for="task in tasks" :key="task.id" class="entry">
          <div>
            <strong>{{ task.title }}</strong>
            <p>{{ task.node }}</p>
          </div>
          <div class="actions">
            <LxButton size="sm" variant="primary" @click="decide(task.id, true)">通过</LxButton>
            <LxButton size="sm" variant="danger" @click="decide(task.id, false)">驳回</LxButton>
          </div>
        </div>
      </section>
      <section class="panel">
        <h2>我的申请</h2>
        <p v-if="!workflows.mine.length && !busy">暂无申请</p>
        <div v-for="request in workflows.mine" :key="request.id" class="entry">
          <span>{{ request.title }}</span>
          <LxStatusTag :label="states[request.state]" :status="request.state" />
        </div>
      </section>
    </div>
    <section class="panel">
      <h2>已发布的流程</h2>
      <p v-if="!workflows.designs.length && !busy">暂无可用流程</p>
      <div v-for="design in workflows.designs" :key="design.id" class="entry">
        <label class="actions">
          <input v-model="selected" :value="design.id" name="process" type="radio" />
          <strong>{{ design.name }}</strong>
          <span>{{ design.stepCount }} 个节点</span>
        </label>
        <LxButton size="sm" @click="diagram(design.id)">下载 BPMN</LxButton>
      </div>
      <div v-if="selected" v-perm="'system:workflow:start'" class="fields">
        <label>申请标题<LxInput v-model="title" maxlength="60" /></label>
        <LxButton :disabled="!title.trim()" variant="primary" @click="start">发起申请</LxButton>
      </div>
    </section>
    <WorkflowDesigner v-if="canDesign" :key="revision" @publish="publish" />
  </ExtensionPage>
</template>
