<script lang="ts" setup>
import { highlightParts } from '../menuTree';

defineProps<{ text: string; keyword: string }>();
</script>

<template>
  <template v-if="!keyword.trim()">{{ text }}</template>
  <template v-else>
    <template v-for="(part, index) in highlightParts(text, keyword)" :key="index">
      <mark v-if="part.match" class="resource-highlight">{{ part.text }}</mark>
      <template v-else>{{ part.text }}</template>
    </template>
  </template>
</template>

<style scoped>
.resource-highlight {
  border-radius: 2px;
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
</style>
