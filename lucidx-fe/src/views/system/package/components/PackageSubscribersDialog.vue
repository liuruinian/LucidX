<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { getPackageSubscribers } from '@/api/package';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import { useTable } from '@/composables/useTable';
import type { ProductPackage, PackageSubscriber } from '@/types/system';
const props = defineProps<{ target: ProductPackage }>();
const emit = defineEmits<{ close: [refreshList: boolean] }>();
const { rows, total, pageNum, pageSize, filters, loading, error, load, applyFilters } =
  useTable<PackageSubscriber>({
    fetchData: (query) => getPackageSubscribers(props.target.id, query),
  });
const keyword = ref('');
let refreshList = false;

async function read(search = false) {
  try {
    const page = search ? await applyFilters({ keyword: keyword.value.trim() }) : await load();
    if (!page) return;
    const lastPage = Math.max(1, Math.ceil(Number(page.total) / pageSize.value));
    // 只有未筛选的总数可与产品包列表比较。翻页期间企业解绑时也要刷新原列表。
    if (!filters.value.keyword && Number(page.total) !== Number(props.target.tenantCount)) {
      refreshList = true;
    }
    if (pageNum.value > lastPage) {
      refreshList = true;
      pageNum.value = lastPage;
      if (Number(page.total) > 0) await load();
    }
  } catch {
    // useTable 只保留最新的读取错误，重试使用最近一次查询。
  }
}
function reset() {
  keyword.value = '';
  void read(true);
}
function close() {
  emit('close', refreshList);
}
onMounted(() => read());
</script>
<template>
  <LxDialog
    :open="true"
    title="绑定租户"
    width="640px"
    :description="target.packageName + '（' + target.packageCode + '）'"
    @update:open="
      (v) => {
        if (!v) close();
      }
    "
  >
    <form @submit.prevent="read(true)">
      <LxInput
        v-model="keyword"
        aria-label="绑定企业关键字"
        placeholder="租户编码或名称"
        clearable
      />
      <LxButton
        type="submit"
        variant="primary"
        :loading="loading && keyword.trim() === (filters.keyword ?? '')"
        >查询</LxButton
      >
      <LxButton variant="ghost" @click="reset">重置</LxButton>
    </form>
    <p v-if="error" role="alert">
      绑定租户读取失败。<LxButton size="sm" @click="read()">重试</LxButton>
    </p>
    <template v-else>
      <p v-if="loading" role="status">正在读取绑定企业…</p>
      <ul v-else-if="rows.length" aria-label="企业列表">
        <li v-for="tenant in rows" :key="tenant.tenantId">
          <div>
            {{ tenant.tenantName }}<code>{{ tenant.tenantCode }}</code>
          </div>
          <LxStatusTag :status="tenant.status" />
        </li>
      </ul>
      <p v-else>{{ filters.keyword ? '没有匹配的企业。' : '目前未绑定任何企业。' }}</p>
      <LxPagination
        v-model:page="pageNum"
        v-model:size="pageSize"
        :total="total"
        :disabled="loading"
        @change="read()"
      />
    </template>
    <template #footer><LxButton @click="close">关闭</LxButton></template>
  </LxDialog>
</template>
<style scoped lang="scss">
form {
  display: flex;
  gap: var(--c-s2);
  margin-bottom: var(--c-s3);
  :deep(.lx-input) {
    flex: 1;
  }
}
ul {
  list-style: none;
  padding: 0;
  margin: 0;
}
li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  padding-block: var(--c-s3);
  border-bottom: 1px solid var(--c-line);
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
}
code {
  display: block;
  font-family: var(--c-font-mono);
  font-size: var(--c-text-sm);
  color: var(--c-ink-500);
  margin-top: var(--c-s1);
}
p {
  font-size: var(--c-text-md);
  color: var(--c-ink-600);
}
[role='alert'] {
  color: var(--c-danger-fg);
}
@media (max-width: 540px) {
  form {
    flex-wrap: wrap;
    :deep(.lx-input) {
      flex-basis: 100%;
    }
  }
}
</style>
