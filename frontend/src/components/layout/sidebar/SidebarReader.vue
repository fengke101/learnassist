<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useReaderStore } from '@/stores/reader'
import { formatDuration, formatSize } from '@/utils/doc'

const route = useRoute()
const router = useRouter()
const reader = useReaderStore()
const { doc, content, loading } = storeToRefs(reader)

const docType = computed(() => doc.value?.type)

/** 当前定位，用于目录高亮 */
const activePage = computed(() => {
  const v = route.query.page
  return typeof v === 'string' && v ? Number(v) : 1
})
const activeTime = computed(() => {
  const v = route.query.t
  return typeof v === 'string' && v ? Number(v) * 1000 : 0
})

function gotoPage(no: number) {
  void router.replace({ query: { ...route.query, page: String(no) } })
}

function gotoTime(ms: number) {
  void router.replace({ query: { ...route.query, t: String(Math.round(ms) / 1000) } })
}

/** 目录类型由文档类型决定 */
const tocKind = computed<'pages' | 'transcript' | 'images' | 'none'>(() => {
  switch (docType.value) {
    case 'PDF':
    case 'PPTX':
      return 'pages'
    case 'AUDIO':
      return 'transcript'
    case 'IMAGE':
      return 'images'
    case 'DOCX':
    case 'MARKDOWN':
      return 'none'
    default:
      return 'none'
  }
})
</script>

<template>
  <div class="sn-head">
    <span>目录</span>
  </div>

  <div class="sn-body">
    <div v-if="loading" class="sn-note">正在加载…</div>

    <template v-else-if="doc && content">
      <div class="info">
        <div class="info__title">{{ doc.title }}</div>
        <div class="info__meta">
          <span v-if="doc.type !== 'AUDIO' && doc.pageCount">{{ doc.pageCount }} 页</span>
          <span v-if="doc.sizeBytes">{{ formatSize(doc.sizeBytes) }}</span>
          <span v-if="content.durationMs">{{ formatDuration(content.durationMs) }}</span>
        </div>
      </div>

      <!-- 分页目录 -->
      <div v-if="tocKind === 'pages'" class="sn-group">
        <div class="sn-label">页面 · {{ content.pages.length }}</div>
        <button
          v-for="p in content.pages"
          :key="p.pageNo"
          class="sn-item"
          :class="{ 'is-active': activePage === p.pageNo }"
          @click="gotoPage(p.pageNo)"
        >
          <span class="sn-item__idx">{{ p.pageNo }}</span>
          <span class="sn-item__ell">{{ p.title || '第 ' + p.pageNo + ' 页' }}</span>
        </button>
      </div>

      <!-- 转写目录 -->
      <div v-else-if="tocKind === 'transcript'" class="sn-group">
        <div class="sn-label">转写 · {{ content.transcript?.length ?? 0 }} 段</div>
        <button
          v-for="s in content.transcript ?? []"
          :key="s.id"
          class="sn-item sn-item--seg"
          :class="{ 'is-active': activeTime >= s.startMs && activeTime < s.endMs }"
          @click="gotoTime(s.startMs)"
        >
          <span class="sn-item__idx">{{ formatDuration(s.startMs) }}</span>
          <span class="sn-item__ell">{{ s.text.slice(0, 18) }}…</span>
        </button>
      </div>

      <!-- 图片目录 -->
      <div v-else-if="tocKind === 'images'" class="sn-group">
        <div class="sn-label">图片 · {{ content.images?.length ?? 0 }}</div>
        <button
          v-for="(_, i) in content.images ?? []"
          :key="i"
          class="sn-item"
          :class="{ 'is-active': activePage === i + 1 }"
          @click="gotoPage(i + 1)"
        >
          <span class="sn-item__idx">{{ i + 1 }}</span>
          <span class="sn-item__ell">第 {{ i + 1 }} 张</span>
        </button>
      </div>

      <div v-else class="sn-note">这份文档没有分页目录，直接阅读即可。</div>
    </template>

    <div v-else class="sn-note">没有正在阅读的文档。</div>
  </div>
</template>

<style scoped lang="scss">
.info {
  margin: 8px 8px 14px;
  padding: 10px 11px;
  background: var(--head-bg);
  border: 1px solid var(--line);
  border-radius: 7px;

  &__title {
    font-size: 12px;
    font-weight: 600;
    color: var(--text);
    line-height: 1.5;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  &__meta {
    margin-top: 4px;
    display: flex;
    gap: 8px;
    font-size: 10.5px;
    color: var(--muted);
  }
}

.sn-item__idx {
  flex: 0 0 30px;
  font-size: 10px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}

.sn-item--seg .sn-item__idx {
  flex-basis: 40px;
}

.sn-item.is-active .sn-item__idx {
  color: var(--primary);
}
</style>
