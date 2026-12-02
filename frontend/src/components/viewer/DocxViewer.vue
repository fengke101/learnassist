<script setup lang="ts">
import { computed } from 'vue'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()

/** DOCX 是连续文档：把所有页的块合并成一整篇文章 */
const allBlocks = computed(() => props.content.pages.flatMap((p) => p.blocks))
</script>

<template>
  <div class="docxv">
    <div class="docxv__scroll">
      <article class="sheet">
        <ContentBlocks :blocks="allBlocks" />
      </article>
    </div>
  </div>
</template>

<style scoped lang="scss">
.docxv {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__scroll {
    flex: 1;
    overflow-y: auto;
    background: #f0ece5;
    padding: 22px 20px 40px;
    min-height: 0;
  }
}

.sheet {
  width: 100%;
  max-width: 700px;
  margin: 0 auto;
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 2px;
  box-shadow: 0 1px 4px rgba(44, 40, 37, 0.08);
  padding: 52px 60px 56px;
}
</style>
