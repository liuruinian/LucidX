<script setup lang="ts">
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
    :title="title"
    :description="description"
    :width="width"
    placement="right"
    :dismissible="dismissible"
    :close-on-outside="closeOnOutside"
  >
    <slot />
    <template v-if="$slots.footer" #footer>
      <slot name="footer" />
    </template>
  </LxDialog>
</template>
