<script lang="ts" setup>
import { onMounted, reactive, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { useAuthStore } from '@/stores/auth';
import { createAiKnowledgeBase, deleteAiKnowledgeBase, getAiKnowledgeBases, ingestAiKnowledgeText, updateAiKnowledgeBase } from '@/api/ai';
import type { AiKnowledgeBase } from '@/types/ai';

const auth = useAuthStore();
const bases = ref<AiKnowledgeBase[]>([]);
const loading = ref(false);
const error = ref('');
const createOpen = ref(false);
const uploadOpen = ref(false);
const selected = ref<AiKnowledgeBase>();
const createName = ref('');
const editingId = ref<string | null>(null);
const upload = reactive({ fileName: '', content: '' });
async function load() { loading.value = true; try { bases.value = await getAiKnowledgeBases(); } catch { error.value = '知识库列表加载失败'; } finally { loading.value = false; } }
function reset() { editingId.value = null; createName.value = ''; }
function edit(item: AiKnowledgeBase) { editingId.value = item.id; createName.value = item.name; createOpen.value = true; }
async function remove(item: AiKnowledgeBase) { if (!window.confirm(`确认删除知识库“${item.name}”吗？`)) return; loading.value = true; try { await deleteAiKnowledgeBase(item.id); await load(); } catch { error.value = '知识库删除失败'; } finally { loading.value = false; } }
async function create() { if (!createName.value.trim()) return; loading.value = true; try { if (editingId.value) await updateAiKnowledgeBase(editingId.value, createName.value); else await createAiKnowledgeBase(createName.value); createOpen.value = false; reset(); await load(); } catch { error.value = '知识库保存失败'; } finally { loading.value = false; } }
async function ingest() { if (!selected.value || !upload.fileName.trim() || !upload.content.trim()) return; loading.value = true; try { await ingestAiKnowledgeText(selected.value.id, { ...upload, contentType: 'text/markdown' }); uploadOpen.value = false; upload.fileName = ''; upload.content = ''; } catch { error.value = '文档上传失败'; } finally { loading.value = false; } }
onMounted(load);
</script>
<template><div class="ai-resource-page"><header class="ai-resource-page__header"><div><h1>知识库</h1><p>创建、编辑知识库并上传 TXT 或 Markdown 文档。</p></div><div class="ai-resource-page__actions"><LxButton size="sm" variant="secondary" @click="load">刷新</LxButton><LxButton v-if="auth.hasPermission('ai:knowledge:create')" size="sm" @click="reset();createOpen=true">新建知识库</LxButton></div></header><p v-if="error" class="ai-resource-page__error">{{ error }}</p><section class="ai-resource-page__panel"><div v-if="!bases.length" class="ai-resource-page__empty">暂无知识库</div><table v-else class="ai-resource-page__table"><thead><tr><th>名称</th><th>Collection</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="item in bases" :key="item.id"><td>{{ item.name }}</td><td>{{ item.collectionName }}</td><td>{{ item.enabled ? '启用' : '停用' }}</td><td><LxButton v-if="auth.hasPermission('ai:knowledge:update')" size="sm" variant="ghost" @click="edit(item)">编辑</LxButton><LxButton v-if="auth.hasPermission('ai:knowledge:upload')" size="sm" variant="secondary" @click="selected=item;uploadOpen=true">上传文档</LxButton><LxButton v-if="auth.hasPermission('ai:knowledge:delete')" size="sm" variant="danger" @click="remove(item)">删除</LxButton></td></tr></tbody></table></section><LxDialog v-model:open="createOpen" :title="editingId ? '编辑知识库' : '新建知识库'"><form class="ai-form" @submit.prevent="create"><label>名称<LxInput v-model="createName" placeholder="例如产品文档" /></label><div class="ai-form__actions"><LxButton variant="secondary" type="button" @click="createOpen=false">取消</LxButton><LxButton :loading="loading" type="submit">保存</LxButton></div></form></LxDialog><LxDialog v-model:open="uploadOpen" title="上传文档"><form class="ai-form" @submit.prevent="ingest"><label>文件名<LxInput v-model="upload.fileName" placeholder="manual.md" /></label><label>Markdown 内容<textarea v-model="upload.content" rows="12" /></label><div class="ai-form__actions"><LxButton variant="secondary" type="button" @click="uploadOpen=false">取消</LxButton><LxButton :loading="loading" type="submit">上传</LxButton></div></form></LxDialog></div></template>
<style scoped lang="scss">.ai-resource-page{display:grid;gap:var(--c-s5)}.ai-resource-page__header{display:flex;justify-content:space-between;gap:var(--c-s4);align-items:flex-start}h1{margin:0;font-size:var(--c-text-2xl);color:var(--c-ink-900)}.ai-resource-page__header p{margin:var(--c-s1) 0 0;color:var(--c-ink-500)}.ai-resource-page__actions{display:flex;gap:var(--c-s2)}.ai-resource-page__panel{padding:var(--c-s5);border:1px solid var(--c-line);border-radius:var(--c-r-md);background:var(--c-paper)}.ai-resource-page__empty,.ai-resource-page__error{color:var(--c-ink-500)}.ai-resource-page__error{color:var(--c-danger-fg)}.ai-resource-page__table{width:100%;border-collapse:collapse}th,td{padding:var(--c-s3);border-bottom:1px solid var(--c-line);text-align:left}th{color:var(--c-ink-500);font-size:var(--c-text-sm)}.ai-form{display:grid;gap:var(--c-s4)}.ai-form label{display:grid;gap:var(--c-s1);color:var(--c-ink-700)}.ai-form__actions{display:flex;justify-content:flex-end;gap:var(--c-s2)}textarea{width:100%;padding:var(--c-s3);border:1px solid var(--c-control-border);border-radius:var(--c-r-sm);font:inherit;resize:vertical}</style>
