<script lang="ts" setup>
import { onMounted, reactive, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { useAuthStore } from '@/stores/auth';
import { createAiSupplier, deleteAiSupplier, getAiSuppliers, updateAiSupplier } from '@/api/ai';
import type { AiSupplier } from '@/types/ai';

const auth = useAuthStore();
const suppliers = ref<AiSupplier[]>([]);
const loading = ref(false);
const error = ref('');
const open = ref(false);
const form = reactive({ name: '', baseUrl: '', apiKey: '' });
const editingId = ref<string | null>(null);

async function load() {
  loading.value = true;
  error.value = '';
  try { suppliers.value = await getAiSuppliers(); } catch { error.value = '供应商列表加载失败'; }
  finally { loading.value = false; }
}

function reset() { form.name = ''; form.baseUrl = ''; form.apiKey = ''; editingId.value = null; }

function edit(item: AiSupplier) { editingId.value = item.id; form.name = item.name; form.baseUrl = item.baseUrl; form.apiKey = ''; open.value = true; }

async function remove(item: AiSupplier) {
  if (!window.confirm(`确认删除供应商“${item.name}”吗？`)) return;
  loading.value = true;
  try { await deleteAiSupplier(item.id); await load(); } catch { error.value = '供应商删除失败'; } finally { loading.value = false; }
}

async function submit() {
  if (!form.name.trim() || !form.baseUrl.trim() || !form.apiKey.trim()) return;
  loading.value = true;
  try { if (editingId.value) await updateAiSupplier(editingId.value, { ...form }); else await createAiSupplier({ ...form }); open.value = false; reset(); await load(); }
  catch { error.value = '供应商创建失败，请检查权限和地址'; }
  finally { loading.value = false; }
}

onMounted(load);
</script>

<template>
  <div class="ai-resource-page">
    <header class="ai-resource-page__header">
      <div><h1>模型供应商</h1><p>配置 OpenAI 兼容供应商，密钥只在创建时提交。</p></div>
      <div class="ai-resource-page__actions">
        <LxButton size="sm" variant="secondary" @click="load">刷新</LxButton>
        <LxButton v-if="auth.hasPermission('ai:supplier:create')" size="sm" @click="reset(); open = true">新建供应商</LxButton>
      </div>
    </header>
    <p v-if="error" class="ai-resource-page__error">{{ error }}</p>
    <section class="ai-resource-page__panel">
      <div v-if="loading && !suppliers.length" class="ai-resource-page__empty">加载中…</div>
      <div v-else-if="!suppliers.length" class="ai-resource-page__empty">暂无供应商</div>
      <table v-else class="ai-resource-page__table"><thead><tr><th>名称</th><th>地址</th><th>密钥</th><th>状态</th><th>操作</th></tr></thead>
        <tbody><tr v-for="item in suppliers" :key="item.id"><td>{{ item.name }}</td><td>{{ item.baseUrl }}</td><td>{{ item.keySuffix }}</td><td>{{ item.enabled ? '启用' : '停用' }}</td><td><LxButton v-if="auth.hasPermission('ai:supplier:update')" size="sm" variant="ghost" @click="edit(item)">编辑</LxButton><LxButton v-if="auth.hasPermission('ai:supplier:delete')" size="sm" variant="danger" @click="remove(item)">删除</LxButton></td></tr></tbody>
      </table>
    </section>
    <LxDialog v-model:open="open" :title="editingId ? '编辑供应商' : '新建供应商'" description="API Key 只会提交到后端并以密文保存。">
      <form class="ai-form" @submit.prevent="submit"><label>名称<LxInput v-model="form.name" placeholder="例如 StepFun" /></label><label>Base URL<LxInput v-model="form.baseUrl" placeholder="https://api.stepfun.com/v1" /></label><label>API Key<LxInput v-model="form.apiKey" show-password type="password" /></label><div class="ai-form__actions"><LxButton variant="secondary" type="button" @click="open=false">取消</LxButton><LxButton :loading="loading" type="submit">创建</LxButton></div></form>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.ai-resource-page { display: grid; gap: var(--c-s5); }
.ai-resource-page__header { display: flex; justify-content: space-between; gap: var(--c-s4); align-items: flex-start; }
h1 { margin: 0; font-size: var(--c-text-2xl); color: var(--c-ink-900); }
.ai-resource-page__header p { margin: var(--c-s1) 0 0; color: var(--c-ink-500); }
.ai-resource-page__actions { display: flex; gap: var(--c-s2); }
.ai-resource-page__panel { padding: var(--c-s5); border: 1px solid var(--c-line); border-radius: var(--c-r-md); background: var(--c-paper); }
.ai-resource-page__empty, .ai-resource-page__error { color: var(--c-ink-500); }
.ai-resource-page__error { color: var(--c-danger-fg); }
.ai-resource-page__table { width: 100%; border-collapse: collapse; } th, td { padding: var(--c-s3); border-bottom: 1px solid var(--c-line); text-align: left; } th { color: var(--c-ink-500); font-size: var(--c-text-sm); } td { color: var(--c-ink-800); }
.ai-form { display: grid; gap: var(--c-s4); } .ai-form label { display: grid; gap: var(--c-s1); color: var(--c-ink-700); } .ai-form__actions { display: flex; justify-content: flex-end; gap: var(--c-s2); }
</style>
