<script setup lang="ts">
import { computed, ref } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import type { ProductPackageImpact, Resource } from '@/types/system';
import { PACKAGE_RESOURCE_TYPE_LABELS } from '../packageTree';

const props = defineProps<{
  name: string;
  code: string;
  impact: ProductPackageImpact;
  resources: Map<string, Resource>;
  selection: string[];
  saving: boolean;
}>();
const emit = defineEmits<{ cancel: []; confirm: [] }>();
const accepted = ref(false);
const destructive = computed(
  () => props.impact.removedCount > 0 || Number(props.impact.roleGrantsToRevoke) > 0,
);
const retained = computed(() => {
  const removed = new Set(
    props.impact.removedResources.map((id) => props.resources.get(id)?.perms).filter(Boolean),
  );
  return props.selection.filter((id) => {
    const perm = props.resources.get(id)?.perms;
    return !!perm && removed.has(perm);
  });
});
const groups = computed(() => [
  { name: '回收资源', ids: props.impact.removedResources },
  { name: '新增资源', ids: props.impact.addedResources },
]);
function label(id: string) {
  const node = props.resources.get(id);
  return node
    ? PACKAGE_RESOURCE_TYPE_LABELS[node.resourceType] +
        ' · ' +
        node.resourceName +
        '（' +
        node.resourceCode +
        '）'
    : '目录外资源 #' + id;
}
function confirm() {
  if (!props.saving && (!destructive.value || accepted.value)) emit('confirm');
}
</script>
<template>
  <LxDialog
    :open="true"
    title="确认同步产品包变更"
    :description="name + '（' + code + '）'"
    :dismissible="!saving"
    :close-on-outside="false"
    width="600px"
    @update:open="
      (value) => {
        if (!value && !saving) emit('cancel');
      }
    "
  >
    <div class="impact">
      <dl>
        <div>
          <dt>受影响租户</dt>
          <dd>{{ impact.affectedTenants }} 个</dd>
        </div>
        <div>
          <dt>变更后资源总数</dt>
          <dd>{{ impact.totalResourceCount }} 项</dd>
        </div>
        <div>
          <dt>新增 / 回收资源</dt>
          <dd>+{{ impact.addedCount }} / -{{ impact.removedCount }}</dd>
        </div>
        <div>
          <dt>需重新登录的租户</dt>
          <dd>{{ impact.sessionInvalidatedTenants }} 个</dd>
        </div>
        <div class="wide">
          <dt>清理超权角色授权</dt>
          <dd>{{ impact.roleGrantsToRevoke }} 行（{{ impact.rolesAffected }} 个角色）</dd>
        </div>
      </dl>
      <p v-if="Number(impact.affectedTenants)">
        手工授权会保留。新增资源进入租户权限池，已有角色需另行授权。已回收的角色授权不会自动恢复。
      </p>
      <p v-else>当前没有绑定企业，本次仅修改产品包模板。</p>
      <div v-if="retained.length" class="note" role="status">
        以下 {{ retained.length }} 项仍使用相同权限标识，仅移除对应按钮或接口可能仍保留操作权限。
        <ul>
          <li v-for="id in retained" :key="id">{{ label(id) }}</li>
        </ul>
      </div>
      <template v-for="group of groups" :key="group.name">
        <details v-if="group.ids.length" :open="group.ids.length <= 8">
          <summary>{{ group.name }}（{{ group.ids.length }}）</summary>
          <ul>
            <li v-for="id of group.ids" :key="id">{{ label(id) }}</li>
          </ul>
        </details>
      </template>
      <label v-if="destructive" class="note"
        ><input v-model="accepted" :disabled="saving" aria-label="确认回收资源" type="checkbox" />
        我已核对回收范围及角色授权影响。</label
      >
    </div>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="emit('cancel')">取消</LxButton>
      <LxButton
        variant="primary"
        :disabled="destructive && !accepted"
        :loading="saving"
        @click="confirm"
        >确认同步并保存</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
.impact {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s3);
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
  line-height: var(--c-lh-normal);
}
dl {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s2);
  margin: 0;
  div {
    padding: var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
  }
  .wide {
    grid-column: 1/-1;
  }
}
dt,
p {
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  margin: 0;
}
dd {
  font-weight: 600;
  margin: var(--c-s1) 0 0;
}
summary {
  cursor: pointer;
  font-weight: 500;
}
ul {
  max-height: 180px;
  overflow: auto;
  padding-left: var(--c-s5);
  margin: var(--c-s2) 0 0;
  font-size: var(--c-text-sm);
}
.note {
  padding: var(--c-s3);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
  border-radius: var(--c-r-md);
}
</style>
