<script lang="ts" setup>
import { computed, nextTick, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { useDictStore } from '@/stores/dict';
import { errorMessage, revision, statuses, type Change, type Editor } from '../dictionary';

const props = defineProps<{ target: Editor }>();
const emit = defineEmits<{ close: []; saved: [change: Change]; refresh: [] }>();
const store = useDictStore();
const type = props.target.type;
const typeForm = props.target.kind === 'type';
const item = !('item' in props.target) ? undefined : props.target.item;
const viewing = props.target.kind === 'view';
const editing = typeForm ? !!type : !!item;
const builtIn = !!(type?.systemFlag || item?.systemFlag);
const title = viewing
  ? '字典项详情'
  : (editing ? '编辑' : '新建') + (typeForm ? '字典类型' : '字典项');
const code = ref(type?.typeCode ?? '');
const name = ref(typeForm ? (type?.typeName ?? '') : (item?.label ?? ''));
const value = ref(item?.value ?? '');
const rank = ref(String(item?.sortNo ?? 0));
const remark = ref(typeForm ? (type?.description ?? '') : (item?.remark ?? ''));
const status = ref(typeForm ? (type?.status ?? 'ACTIVE') : (item?.status ?? 'ACTIVE'));
const saving = ref(false);
const failure = ref('');
const field = ref('');
const form = ref<HTMLFormElement>();
const alert = ref<HTMLElement>();
const dirty = computed(() => {
  if (!editing) return true;
  if (typeForm && type)
    return (
      type.typeName !== name.value.trim() ||
      (type.description ?? '') !== remark.value.trim() ||
      status.value !== type.status
    );
  return (
    !!item &&
    (item.label !== name.value.trim() ||
      item.value !== value.value.trim() ||
      (item.remark ?? '') !== remark.value.trim() ||
      item.status !== status.value ||
      String(item.sortNo) !== rank.value)
  );
});

function clearError() {
  failure.value = '';
  field.value = '';
}

function validate() {
  if (typeForm && !/^[a-z][a-z0-9_]{2,63}$/.test(code.value.trim())) {
    field.value = 'code';
    return '类型编码为 3 至 64 位，以小写字母开头，可包含小写字母、数字和下划线。';
  }
  if (!name.value.trim() || name.value.trim().length > 128) {
    field.value = 'name';
    return (typeForm ? '类型名称' : '标签') + '不能为空，最多 128 个字符。';
  }
  if (!typeForm && (!value.value.trim() || value.value.trim().length > 128)) {
    field.value = 'value';
    return '字典值不能为空，最多 128 个字符。';
  }
  if (!typeForm && (!/^\d+$/.test(rank.value) || Number(rank.value) > 2147483647)) {
    field.value = 'rank';
    return '排序必须是 0 至 2147483647 之间的整数。';
  }
  if (remark.value.trim().length > 255) {
    field.value = 'remark';
    return (typeForm ? '说明' : '备注') + '最多 255 个字符。';
  }
  return '';
}

async function submit() {
  if (saving.value || viewing || !dirty.value) return;
  clearError();
  failure.value = validate();
  if (failure.value) {
    await nextTick();
    (form.value?.querySelector<HTMLElement>('[aria-invalid=true]') ?? alert.value)?.focus();
    return;
  }
  saving.value = true;
  try {
    if (typeForm) {
      const data = { typeName: name.value.trim(), description: remark.value.trim() };
      if (type)
        await store.updateType({
          ...data,
          id: type.id,
          status: status.value,
          expectedRevision: revision(type),
        });
      else await store.createType({ ...data, typeCode: code.value.trim() });
      emit('saved', {
        message: type ? '字典类型已更新' : '字典类型已创建',
        typeCode: code.value.trim(),
      });
    } else if (type) {
      const data = {
        label: name.value.trim(),
        value: value.value.trim(),
        sortNo: Number(rank.value),
        status: status.value,
        remark: remark.value.trim(),
      };
      if (item) {
        await store.updateItem(
          { ...data, id: item.id, expectedRevision: revision(item) },
          type.typeCode,
        );
        emit('saved', { message: '字典项已更新' });
      } else {
        const id = await store.createItem({ ...data, typeCode: type.typeCode });
        emit('saved', { message: '字典项已创建', created: { id, value: data.value } });
      }
    }
  } catch (cause) {
    failure.value = errorMessage(cause, '保存结果未确认，请重新加载后核对。');
    await nextTick();
    alert.value?.focus();
  } finally {
    saving.value = false;
  }
}
</script>
<template>
  <LxDialog
    :open="true"
    :title="title"
    :width="typeForm ? '520px' : '560px'"
    :dismissible="!saving"
    :close-on-outside="viewing"
    :description="
      typeForm
        ? '全局字典由各企业共享。创建后不可修改类型编码。'
        : type?.typeName + '（' + type?.typeCode + '）'
    "
    @update:open="
      (open) => {
        if (!open && !saving) emit('close');
      }
    "
  >
    <dl v-if="viewing && item" class="detail">
      <dt>标签</dt>
      <dd>{{ item.label }}</dd>
      <dt>值</dt>
      <dd>
        <code>{{ item.value }}</code>
      </dd>
      <dt>排序</dt>
      <dd>{{ item.sortNo }}</dd>
      <dt>字典项状态</dt>
      <dd><LxStatusTag :status="item.status" /></dd>
      <dt>类型状态</dt>
      <dd><LxStatusTag v-if="type" :status="type.status" /></dd>
      <dt>来源</dt>
      <dd>{{ builtIn ? '系统内置' : '自定义' }}</dd>
      <dt>备注</dt>
      <dd>{{ item.remark || '—' }}</dd>
    </dl>
    <form
      v-else
      ref="form"
      id="dict-editor"
      class="form"
      @input="clearError"
      @submit.prevent="submit"
      novalidate
    >
      <label class="full"
        >{{ typeForm ? '类型编码' : '字典类型' }}
        <LxInput
          v-model="code"
          :disabled="saving || !typeForm || editing"
          :invalid="field === 'code'"
          placeholder="如 order_status"
        />
        <small v-if="typeForm && !editing">3 至 64 位，以小写字母开头，可包含数字和下划线。</small>
      </label>
      <label :class="{ full: typeForm }">
        {{ typeForm ? '类型名称' : '标签' }}
        <LxInput
          v-model="name"
          :disabled="saving"
          :invalid="field === 'name'"
          :placeholder="typeForm ? '如 订单状态' : '如 待支付'"
        />
      </label>
      <label v-if="!typeForm"
        >值
        <LxInput
          v-model="value"
          :disabled="saving || (editing && builtIn)"
          :invalid="field === 'value'"
          placeholder="如 PENDING"
        />
      </label>
      <label v-if="!typeForm"
        >排序
        <LxInput
          v-model="rank"
          :disabled="saving"
          :invalid="field === 'rank'"
          inputmode="numeric"
        />
      </label>
      <label v-if="!typeForm || editing"
        >状态
        <LxSelect
          v-model="status"
          :options="statuses"
          :disabled="saving"
          :label="typeForm ? '类型状态' : '字典项状态'"
          @update:model-value="clearError"
        />
      </label>
      <label class="full"
        >{{ typeForm ? '说明' : '备注' }}
        <textarea
          v-model="remark"
          :disabled="saving"
          rows="3"
          placeholder="可选，最多 255 个字符"
          :aria-invalid="field === 'remark' || undefined"
        ></textarea>
      </label>
      <p v-if="typeForm && status === 'DISABLED'" class="full hint">
        停用类型后，业务选项将为空，原有字典项及各自状态会保留。
      </p>
      <p v-if="!typeForm && type?.status === 'DISABLED'" class="full hint">
        当前类型已停用。启用类型后，其中已启用的字典项才可供业务选择。
      </p>
      <p v-if="!typeForm && builtIn" class="full hint">
        系统内置类型下的字典项创建后不可修改值或删除。
      </p>
      <p v-if="!typeForm && item && item.value !== value.trim()" class="full hint">
        修改字典值不会更新已有业务数据，请先核对引用。
      </p>
      <div v-if="failure" ref="alert" tabindex="-1" role="alert" class="full error">
        {{ failure }}
        <LxButton v-if="!field && editing" size="sm" :disabled="saving" @click="emit('refresh')"
          >关闭并刷新</LxButton
        >
      </div>
    </form>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="emit('close')">{{
        viewing ? '关闭' : '取消'
      }}</LxButton>
      <LxButton
        v-if="!viewing"
        form="dict-editor"
        type="submit"
        :disabled="!dirty"
        :loading="saving"
        variant="primary"
        >保存</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
.form,
.detail {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
  margin: 0;
  font-size: var(--c-text-md);
  color: var(--c-ink-700);
}
label {
  display: grid;
  gap: var(--c-s2);
  align-content: start;
  font-weight: 500;
}
.full {
  grid-column: 1/-1;
}
small,
dt {
  color: var(--c-ink-500);
  font-weight: 400;
}
textarea {
  width: 100%;
  resize: vertical;
  min-height: 64px;
  padding: var(--c-s2);
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  background: var(--c-paper);
  color: var(--c-ink-900);
  font: inherit;
}
textarea:focus {
  outline: 2px solid var(--c-brand-600);
}
textarea[aria-invalid='true'] {
  border-color: var(--c-danger-fg);
}
.hint,
.error {
  padding: var(--c-s3);
  margin: 0;
  line-height: 1.6;
  border-radius: var(--c-r-sm);
  overflow-wrap: anywhere;
}
.hint {
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
.error {
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
}
.detail {
  grid-template-columns: auto minmax(0, 1fr);
}
dd {
  margin: 0;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
@media (max-width: 540px) {
  .form {
    grid-template-columns: minmax(0, 1fr);
    gap: var(--c-s3);
  }
}
</style>
