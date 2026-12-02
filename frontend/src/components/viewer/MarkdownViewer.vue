<script setup lang="ts">
import { computed } from 'vue'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()

const allBlocks = computed(() => props.content.pages.flatMap((p) => p.blocks))
</script>

<template>
  <div class="mdv">
    <div class="mdv__scroll">
      <article class="note">
        <ContentBlocks :blocks="allBlocks" />
      </article>
    </div>
  </div>
</template>

<style scoped lang="scss">
/* 笔记视图：比 DOCX 更紧凑，像看自己的 Obsidian */
.mdv {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__scroll {
    flex: 1;
    overflow-y: auto;
    background: var(--bg);
    padding: 24px 20px 40px;
    min-height: 0;
  }
}

.note {
  width: 100%;
  max-width: 660px;
  margin: 0 auto;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  padding: 34px 40px 40px;
}
</style>
