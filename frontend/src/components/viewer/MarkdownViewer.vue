<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import MarkdownIt from 'markdown-it'
import { documentApi } from '@/api/modules/document'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()

// html:false —— 笔记里可能有别人塞的 <script>，不执行原始 HTML 更安全
const md = new MarkdownIt({ html: false, linkify: true, breaks: false })

const loading = ref(true)
const html = ref('')
const error = ref('')

const allBlocks = computed(() => props.content.pages.flatMap((p) => p.blocks))

async function load() {
  loading.value = true
  error.value = ''
  html.value = ''
  try {
    const blob = await documentApi.rawBlob(props.content.docId)
    html.value = md.render(await blob.text())
    loading.value = false
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
    loading.value = false
  }
}

watch(() => props.content.docId, () => void load(), { immediate: true })
</script>

<template>
  <div class="mdv">
    <div class="mdv__bar">
      <span class="mdv__name">{{ content.title }}</span>
      <span class="mdv__tag">{{ error ? '文本模式' : '原版' }}</span>
    </div>

    <div class="mdv__scroll">
      <div v-if="loading" class="mdv__state">正在渲染笔记…</div>

      <div v-else-if="error" class="mdv__fallback">
        <div class="mdv__note">{{ error }}，下面是解析出的文本：</div>
        <article class="note">
          <ContentBlocks :blocks="allBlocks" />
        </article>
      </div>

      <article v-else class="note note--md" v-html="html" />
    </div>
  </div>
</template>

<style scoped lang="scss">
.mdv {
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
    background: var(--bg);
    padding: 24px 20px 40px;
    min-height: 0;
  }

  &__state {
    max-width: 520px;
    margin: 60px auto;
    text-align: center;
    font-size: 12.5px;
    color: var(--muted);
  }

  &__note {
    font-size: 11.5px;
    color: var(--muted);
    margin-bottom: 12px;
    text-align: center;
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

@media (max-width: 767.98px) {
  .mdv__scroll {
    padding: 12px 10px 24px;
  }

  .note {
    padding: 20px 16px 24px;
  }
}

/* markdown-it 吐的是裸 HTML，样式得在这里补 */
.note--md {
  color: var(--text);
  font-size: var(--fs-body);
  line-height: 1.85;

  :deep(h1) {
    font-size: 21px;
    font-weight: 700;
    margin: 8px 0 16px;
    letter-spacing: -0.2px;
  }

  :deep(h2) {
    font-size: 16px;
    font-weight: 680;
    margin: 26px 0 12px;
    padding-bottom: 6px;
    border-bottom: 1px solid var(--line);
  }

  :deep(h3) {
    font-size: 14px;
    font-weight: 650;
    margin: 20px 0 10px;
  }

  :deep(p) {
    margin: 0 0 13px;
    text-align: justify;
  }

  :deep(ul),
  :deep(ol) {
    margin: 0 0 14px;
    padding-left: 22px;
  }

  :deep(li) {
    margin: 3px 0;
  }

  :deep(code) {
    background: var(--sunken);
    border-radius: 3px;
    padding: 1px 5px;
    font-family: ui-monospace, Consolas, 'Fira Code', monospace;
    font-size: 12px;
  }

  :deep(pre) {
    background: var(--sunken);
    border: 1px solid var(--line);
    border-radius: 5px;
    padding: 12px 14px;
    overflow-x: auto;
    margin: 0 0 14px;

    code {
      background: none;
      padding: 0;
      line-height: 1.7;
    }
  }

  :deep(blockquote) {
    margin: 0 0 14px;
    padding: 8px 14px;
    border-left: 3px solid var(--line-2);
    color: var(--muted);
    background: var(--sunken);
  }

  :deep(table) {
    border-collapse: collapse;
    margin: 0 0 14px;
    font-size: 12.5px;

    th,
    td {
      border: 1px solid var(--line-2);
      padding: 5px 10px;
      text-align: left;
    }

    th {
      background: var(--sunken);
      font-weight: 600;
    }
  }

  :deep(hr) {
    border: none;
    border-top: 1px solid var(--line);
    margin: 22px 0;
  }

  :deep(a) {
    color: var(--primary);
  }

  :deep(img) {
    max-width: 100%;
  }
}
</style>
