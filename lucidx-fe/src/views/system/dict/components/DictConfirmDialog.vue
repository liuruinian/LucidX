<script lang="ts" setup>
import { computed, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { useDictStore } from '@/stores/dict';
import { errorMessage, revision, type Change, type Operation } from '../dictionary';

const props = defineProps<{ target: Operation }>();
const emit = defineEmits<{ close: []; saved: [change: Change]; refresh: [] }>();
const store = useDictStore();
const target = props.target;
const type = target.type;
const rows = target.kind === 'removeType' ? [] : target.rows;
const action = target.kind === 'status' ? (target.status === 'ACTIVE' ? '启用' : '停用') : '删除';
const batch = target.kind === 'removeMany' || target.kind === 'status';
const title =
  target.kind === 'removeType' ? '删除字典类型' : (batch ? '批量' : '') + action + '字典项';
const destructive = action !== '启用';
const confirming = ref(false);
const error = ref('');
const code = ref('');
const canConfirm = computed(
  () =>
    !confirming.value &&
    !error.value &&
    (target.kind !== 'removeMany' || code.value === type.typeCode),
);
async function submit() {
  if (!canConfirm.value) return;
  confirming.value = true;
  try {
    if (target.kind === 'removeType') {
      await store.removeType(type.id, revision(type));
    } else {
      if (!rows.length || rows.some((r) => r.typeCode !== type.typeCode))
        throw new Error('所选范围已变化，请重新查询。');
      const ids = rows.map((r) => r.id);
      const selection = {
        typeCode: type.typeCode,
        expectedRevisions: Object.fromEntries(rows.map((r) => [r.id, revision(r)])),
      };
      if (target.kind === 'status')
        await store.changeStatus(ids, target.status, type.typeCode, selection);
      else if (target.kind === 'removeMany') await store.batchRemove(ids, type.typeCode, selection);
      else await store.removeItem(rows[0]!.id, type.typeCode, revision(rows[0]!));
    }
    emit('saved', {
      message:
        target.kind === 'removeType'
          ? '字典类型已删除'
          : '已' + action + ' ' + rows.length + ' 个字典项',
    });
  } catch (cause) {
    error.value = errorMessage(cause, '操作结果未确认，请先刷新再核对。');
  } finally {
    confirming.value = false;
  }
}
</script>
<template>
  <LxDialog
    :open="true"
    :title="title"
    :description="type.typeName + '（' + type.typeCode + '）'"
    width="500px"
    :dismissible="!confirming"
    :close-on-outside="false"
    @update:open="
      (open) => {
        if (!open && !confirming) emit('close');
      }
    "
  >
    <div class="confirmation">
      <p v-if="target.kind === 'removeType'">
        删除该空类型后无法恢复。请先核对使用此编码的业务页面。
      </p>
      <template v-else>
        <p>
          将{{ action }}以下 {{ rows.length }} 个全局字典项。{{
            action === '删除'
              ? '删除无法恢复，已有业务数据不会同步修改。'
              : '此操作会影响共享该字典的企业。'
          }}
        </p>
        <ul>
          <li v-for="row in rows" :key="row.id">
            <span>{{ row.label }}</span><code>{{ row.value }}</code>
          </li>
        </ul>
        <label v-if="target.kind === 'removeMany'"
          >输入类型编码 <strong>{{ type.typeCode }}</strong> 确认删除
          <LxInput
            v-model="code"
            aria-label="确认类型编码"
            :disabled="confirming"
            autocomplete="off"
          />
        </label>
      </template>
      <div v-if="error" role="alert">
        {{ error }}
        <LxButton size="sm" @click="emit('refresh')">关闭并刷新</LxButton>
      </div>
    </div>
    <template #footer>
      <LxButton variant="ghost" :disabled="confirming" @click="emit('close')">取消</LxButton>
      <LxButton
        :variant="destructive ? 'danger' : 'primary'"
        :disabled="!canConfirm"
        :loading="confirming"
        @click="submit"
        >{{ batch ? '确认' + action : '确认' }}</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
.confirmation {
  display: grid;
  gap: var(--c-s3);
  color: var(--c-ink-700);
  font-size: var(--c-text-lg);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
p,
ul {
  margin: 0;
}
ul {
  max-height: 32dvh;
  overflow: auto;
  list-style: none;
  padding: var(--c-s2) var(--c-s3);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);
}
li {
  display: flex;
  justify-content: space-between;
  gap: var(--c-s3);
  padding: var(--c-s1) 0;
}
code {
  font-family: var(--c-font-mono);
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}
label :deep(.lx-input) {
  margin-top: var(--c-s2);
}
[role='alert'] {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
}
</style>
