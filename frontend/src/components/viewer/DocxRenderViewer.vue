<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { renderAsync } from 'docx-preview'
import { documentApi } from '@/api/modules/document'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()

const loading = ref(true)
const error = ref('')
const box = ref<HTMLElement | null>(null)

const allBlocks = computed(() => props.content.pages.flatMap((p) => p.blocks))

/** 老 .doc 是二进制格式，docx-preview 只认 OOXML，直接走文本 */
const isLegacyDoc = computed(() => (props.format ?? '').toLowerCase() === 'doc')

async function load() {
  loading.value = true
  error.value = ''
  if (isLegacyDoc.value) {
    loading.value = false
    error.value = '.doc 是 Word 97-2003 的二进制格式，浏览器端没有渲染器'
    return
  }
  try {
    const blob = await documentApi.rawBlob(props.content.docId)
    await nextTick()
    if (!box.value) throw new Error('渲染容器未就绪')
    await renderAsync(blob, box.value, undefined, {
      className: 'docx',
      inWrapper: true,
      breakPages: true,
      ignoreLastRenderedPageBreak: false,
      experimental: true,
    })
    loading.value = false
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
    loading.value = false
  }
}

watch(() => props.content.docId, () => void load(), { immediate: true })
</script>

<template>
  <div class="docxr">
    <div class="docxr__bar">
      <span class="docxr__name">{{ content.title }}</span>
      <span class="docxr__tag">{{ isLegacyDoc ? '文本模式' : '原版' }}</span>
    </div>

    <div class="docxr__scroll">
      <div v-if="loading" class="docxr__state">正在渲染原始文档…</div>

      <div v-else-if="error" class="docxr__fallback">
        <div class="docxr__note">{{ error }}，下面是解析出的文本：</div>
        <article class="sheet">
          <ContentBlocks :blocks="allBlocks" />
        </article>
      </div>

      <div v-show="!error" ref="box" class="docxr__doc" />
    </div>
  </div>
</template>

<style scoped lang="scss">
.docxr {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__bar {
    flex: 0 0 44px;
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 0 16px;
    border-bottom: 1px solid var(--line);
    background: var(--card);
  }

  &__name {
    font-size: 12px;
    color: var(--text-2);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__tag {
    margin-left: auto;
    font-size: 10px;
    color: var(--muted-2);
    border: 1px solid var(--line-2);
    border-radius: 4px;
    padding: 1px 6px;
  }

  &__scroll {
    flex: 1;
    overflow-y: auto;
    background: #f0ece5;
    padding: 22px 20px 40px;
    min-height: 0;
  }

  &__state {
    max-width: 520px;
    margin: 60px auto;
    text-align: center;
    font-size: 12.5px;
    color: var(--muted);
  }

  &__doc {
    /* docx-preview 自己生成白纸，这里只负责居中 */
    max-width: 820px;
    margin: 0 auto;
  }

  &__fallback {
    max-width: 700px;
    margin: 0 auto;
  }

  &__note {
    font-size: 11.5px;
    color: var(--muted);
    margin-bottom: 12px;
    text-align: center;
  }
}

.sheet {
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 2px;
  box-shadow: 0 1px 4px rgba(44, 40, 37, 0.08);
  padding: 52px 60px 56px;
}

/* 手机：docx-preview 默认按 A4 固定宽度（~816px）出白纸，窄屏会被裁掉左右半边。
   改成 100% 宽并收紧页边距，让正文重新排版在屏内。 */
@media (max-width: 767.98px) {
  .docxr {
    &__bar {
      padding: 0 10px;
      gap: 6px;
    }

    &__name {
      min-width: 0;
      flex: 1;
    }

    &__scroll {
      padding: 10px 8px 24px;
    }

    &__doc {
      max-width: 100%;

      :deep(.docx-wrapper) {
        padding: 0 !important;
        background: transparent !important;
        display: block !important;
      }

      :deep(section.docx) {
        width: 100% !important;
        min-width: 0 !important;
        max-width: 100% !important;
        padding: 18px 14px !important;
        margin: 0 0 12px !important;
        box-sizing: border-box;
        box-shadow: none !important;
      }

      :deep(section.docx p),
      :deep(section.docx li),
      :deep(section.docx h1),
      :deep(section.docx h2),
      :deep(section.docx h3) {
        word-break: break-word;
        overflow-wrap: anywhere;
      }

      :deep(section.docx table) {
        display: block;
        width: 100% !important;
        overflow-x: auto;
      }
    }
  }

  .sheet {
    padding: 20px 14px;
  }
}
</style>
