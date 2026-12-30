<script lang="ts" setup>
import { onMounted, reactive, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import { useAuthStore } from '@/stores/auth';
import { createAiAgent, deleteAiAgent, getAiAgents, publishAiAgent, updateAiAgent } from '@/api/ai';
import type { AiAgent } from '@/types/ai';

const auth = useAuthStore();
const agents = ref<AiAgent[]>([]);
const loading = ref(false);
const error = ref('');
const open = ref(false);
const editingId = ref<string | null>(null);
const form = reactive({ name: '', slug: '', systemPrompt: '', memoryEnabled: false });
async function load() { loading.value = true; try { agents.value = await getAiAgents(); } catch { error.value = 'Agent 列表加载失败'; } finally { loading.value = false; } }
function reset() { editingId.value = null; form.name = ''; form.slug = ''; form.systemPrompt = ''; form.memoryEnabled = false; }
function edit(item: AiAgent) { editingId.value = item.id; form.name = item.name; form.slug = item.slug; open.value = true; }
async function remove(item: AiAgent) { if (!window.confirm(`确认删除 Agent“${item.name}”吗？`)) return; loading.value = true; try { await deleteAiAgent(item.id); await load(); } catch { error.value = 'Agent 删除失败'; } finally { loading.value = false; } }
async function create() { if (!form.name.trim() || !form.slug.trim() || !form.systemPrompt.trim()) return; loading.value = true; try { if (editingId.value) await updateAiAgent(editingId.value, { ...form }); else await createAiAgent({ ...form }); open.value = false; reset(); await load(); } catch { error.value = 'Agent 保存失败'; } finally { loading.value = false; } }
async function publish(id: string) { loading.value = true; try { await publishAiAgent(id); await load(); } catch { error.value = 'Agent 发布失败'; } finally { loading.value = false; } }
onMounted(load);
</script>
<template><div class="ai-resource-page"><header class="ai-resource-page__header"><div><h1>Agent 管理</h1><p>创建草稿、编辑配置并发布公开 Agent。</p></div><div class="ai-resource-page__actions"><LxButton size="sm" variant="secondary" @click="load">刷新</LxButton><LxButton v-if="auth.hasPermission('ai:agent:create')" size="sm" @click="reset();open=true">新建 Agent</LxButton></div></header><p v-if="error" class="ai-resource-page__error">{{ error }}</p><section class="ai-resource-page__panel"><div v-if="!agents.length" class="ai-resource-page__empty">暂无 Agent</div><table v-else class="ai-resource-page__table"><thead><tr><th>名称</th><th>Slug</th><th>草稿/发布</th><th>公开 UUID</th><th>操作</th></tr></thead><tbody><tr v-for="item in agents" :key="item.id"><td>{{ item.name }}</td><td>{{ item.slug }}</td><td>{{ item.draftRevision }} / {{ item.publishedRevision ?? '未发布' }}</td><td>{{ item.publicUuid ?? '—' }}</td><td><LxButton v-if="auth.hasPermission('ai:agent:update')" size="sm" variant="ghost" @click="edit(item)">编辑</LxButton><LxButton v-if="auth.hasPermission('ai:agent:publish') && !item.publishedRevision" size="sm" variant="secondary" @click="publish(item.id)">发布</LxButton><LxButton v-if="auth.hasPermission('ai:agent:delete')" size="sm" variant="danger" @click="remove(item)">删除</LxButton></td></tr></tbody></table></section><LxDialog v-model:open="open" :title="editingId ? '编辑 Agent' : '新建 Agent'"><form class="ai-form" @submit.prevent="create"><label>名称<LxInput v-model="form.name" placeholder="客服 Agent" /></label><label>Slug<LxInput v-model="form.slug" placeholder="customer-support" /></label><label>系统提示词<textarea v-model="form.systemPrompt" rows="8" /></label><label class="ai-form__switch">启用记忆<LxSwitch v-model="form.memoryEnabled" label="启用 Agent 记忆" /></label><div class="ai-form__actions"><LxButton variant="secondary" type="button" @click="open=false">取消</LxButton><LxButton :loading="loading" type="submit">保存</LxButton></div></form></LxDialog></div></template>
<style scoped lang="scss">.ai-resource-page{display:grid;gap:var(--c-s5)}.ai-resource-page__header{display:flex;justify-content:space-between;gap:var(--c-s4);align-items:flex-start}h1{margin:0;font-size:var(--c-text-2xl);color:var(--c-ink-900)}.ai-resource-page__header p{margin:var(--c-s1) 0 0;color:var(--c-ink-500)}.ai-resource-page__actions{display:flex;gap:var(--c-s2)}.ai-resource-page__panel{padding:var(--c-s5);border:1px solid var(--c-line);border-radius:var(--c-r-md);background:var(--c-paper)}.ai-resource-page__empty,.ai-resource-page__error{color:var(--c-ink-500)}.ai-resource-page__error{color:var(--c-danger-fg)}.ai-resource-page__table{width:100%;border-collapse:collapse}th,td{padding:var(--c-s3);border-bottom:1px solid var(--c-line);text-align:left}th{color:var(--c-ink-500);font-size:var(--c-text-sm)}.ai-form{display:grid;gap:var(--c-s4)}.ai-form label{display:grid;gap:var(--c-s1);color:var(--c-ink-700)}.ai-form__actions{display:flex;justify-content:flex-end;gap:var(--c-s2)}.ai-form__switch{display:flex!important;align-items:center;justify-content:space-between}textarea{width:100%;padding:var(--c-s3);border:1px solid var(--c-control-border);border-radius:var(--c-r-sm);font:inherit;resize:vertical}</style>
