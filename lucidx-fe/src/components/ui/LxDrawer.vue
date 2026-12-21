<script lang="ts" setup>
import LxDialog from './LxDialog.vue';

withDefaults(
  defineProps<{
    title: string;
    description?: string;
    width?: string;
    dismissible?: boolean;
    closeOnOutside?: boolean;
  }>(),
  {
    description: undefined,
    width: '420px',
    dismissible: true,
    closeOnOutside: true,
  },
);

const open = defineModel<boolean>('open', { default: false });

defineOptions({ name: 'LxDrawer' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="closeOnOutside"
    :description="description"
    :dismissible="dismissible"
    :title="title"
    :width="width"
    placement="right"
  >
    <slot />
    <template v-if="$slots.footer" #footer>
      <slot name="footer" />
    </template>
  </LxDialog>
</template>
