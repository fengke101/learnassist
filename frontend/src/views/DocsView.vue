<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { useAsync } from '@/composables/useAsync'
import { docIcon, docKind, docMeta, statusClass, statusText } from '@/utils/doc'
import type { DocQuery, DocType, DocumentItem } from '@/types/models'

const TABS: { label: string; type?: DocType }[] = [
  { label: '全部' },
  { label: 'PDF', type: 'PDF' },
  { label: '录音', type: 'AUDIO' },
  { label: '课件', type: 'PPTX' },
  { label: '图片', type: 'IMAGE' },
]

const activeTab = ref('全部')
const keyword = ref('')

const query = computed<DocQuery>(() => ({
  page: 1,
  size: 12,
  keyword: keyword.value.trim() || undefined,
  type: TABS.find((t) => t.label === activeTab.value)?.type,
}))

const { data: pageData, loading, error, reload } = useAsync(
  () => documentApi.list(query.value),
  { records: [] as DocumentItem[], total: 0, page: 1, size: 12 },
)

/** 区分「一份都没有」和「筛选没匹配到」 */
const hasFilter = computed(() => !!keyword.value.trim() || activeTab.value !== '全部')

function clearFilter() {
  activeTab.value = '全部'
  keyword.value = ''
}

watch([activeTab, keyword], () => {
  void reload()
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-head__title">文档库</h1>
        <p class="page-head__sub">
          共 {{ pageData.total }} 份
          <template v-if="loading"> · 加载中…</template>
        </p>
      </div>
      <div class="page-head__actions">
        <button class="btn">
          <AppIcon name="folder" :size="14" />
          新建文件夹
        </button>
        <button class="btn btn--primary">
          <AppIcon name="upload" :size="14" />
          上传资料
        </button>
      </div>
    </div>

    <div class="filters">
      <div class="filters__tabs">
        <button
          v-for="t in TABS"
          :key="t.label"
          class="tab"
          :class="{ 'is-active': activeTab === t.label }"
          @click="activeTab = t.label"
        >
          {{ t.label }}
        </button>
      </div>
      <select class="sel"><option>全部课程</option></select>
      <select class="sel"><option>全部状态</option></select>
      <div class="search">
        <AppIcon name="search" :size="13" />
        <input v-model="keyword" placeholder="搜索文件名…" />
      </div>
    </div>

    <div v-if="error" class="state">
      <span>{{ error }}</span>
      <button class="btn btn--sm" @click="reload()">重试</button>
    </div>

    <div v-else-if="loading" class="grid">
      <div v-for="i in 8" :key="i" class="doc doc--skeleton">
        <div class="sk sk--ico" />
        <div class="sk sk--line" />
        <div class="sk sk--line sk--short" />
      </div>
    </div>

    <div v-else-if="!pageData.records.length" class="card">
      <div v-if="hasFilter" class="empty">
        <div class="empty__ico"><AppIcon name="search" :size="24" /></div>
        <div class="empty__title">没有匹配的文档</div>
        <div class="empty__desc">换个关键词，或者清掉筛选条件试试。</div>
        <button class="btn" @click="clearFilter">清空筛选</button>
      </div>

      <div v-else class="empty empty--lg">
        <div class="empty__ico"><AppIcon name="upload" :size="24" /></div>
        <div class="empty__title">还没有任何资料</div>
        <div class="empty__desc">
          上传课件、课堂录音或板书照片。AI 会把它们整理成一份<br />
          每个结论都能点回原文的笔记。
        </div>
        <div class="empty__actions">
          <button class="btn btn--primary"><AppIcon name="upload" :size="14" />上传第一份资料</button>
          <button class="btn">看看示例</button>
        </div>
        <div class="empty__hint">支持 PDF / PPTX / 图片 / 音频，单份最大 100MB</div>
      </div>
    </div>

    <div v-else class="grid">
      <article v-for="d in pageData.records" :key="d.id" class="doc">
        <div class="doc__top">
          <div class="doc__ico" :class="'doc__ico--' + docKind(d.type)">
            <AppIcon :name="docIcon(d.type)" :size="15" />
          </div>
          <span class="badge" :class="'badge--' + statusClass(d)">{{ statusText(d) }}</span>
        </div>
        <div class="doc__name">{{ d.title }}</div>
        <div v-if="d.progress != null && d.status !== 'READY'" class="doc__bar">
          <i :style="{ width: d.progress + '%' }" />
        </div>
        <div class="doc__foot">
          <span>{{ docMeta(d) }}</span>
          <span>{{ d.updatedAt }}</span>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped lang="scss">
.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  padding: 10px 12px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);

  &__tabs {
    display: flex;
    gap: 6px;
    flex-wrap: wrap;
  }
}

.tab {
  height: 28px;
  padding: 0 12px;
  border-radius: 20px;
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  transition: 0.14s;

  &:hover {
    background: var(--hover-bg);
  }

  &.is-active {
    background: var(--primary);
    border-color: var(--primary);
    color: #fff;
  }
}

.sel {
  height: 28px;
  padding: 0 10px;
  border-radius: var(--r-sm);
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--text-2);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.search {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  margin-left: auto;
  border-radius: var(--r-sm);
  border: 1px solid var(--line-2);
  background: var(--card);
  color: var(--muted);

  input {
    border: none;
    outline: none;
    background: transparent;
    font-family: inherit;
    font-size: 12px;
    color: var(--text);
    width: 170px;

    &::placeholder {
      color: var(--muted-2);
    }
  }
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px;
}

.doc {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  min-height: 132px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--r);
  box-shadow: var(--sh);
  transition: 0.16s;
  cursor: pointer;

  &:not(.doc--skeleton):hover {
    box-shadow: var(--sh-2);
    border-color: var(--line-2);
    transform: translateY(-1px);
  }

  &--skeleton {
    cursor: default;
    gap: 10px;
  }

  &__top {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 6px;
  }

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;

    &--pdf {
      background: var(--red-soft);
      color: var(--red);
    }
    &--audio {
      background: var(--blue-soft);
      color: var(--blue);
    }
    &--ppt {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &--img {
      background: var(--blue-soft);
      color: var(--blue);
    }
  }

  &__name {
    font-size: 12.5px;
    font-weight: 600;
    line-height: 1.45;
    color: var(--text);
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  &__bar {
    height: 3px;
    border-radius: 3px;
    background: var(--sunken);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      background: var(--amber);
    }
  }

  &__foot {
    margin-top: auto;
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 11px;
    color: var(--muted);
    gap: 6px;
  }
}

.state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 48px 20px;
  font-size: 12.5px;
  color: var(--muted);
}

.empty--lg {
  padding: 60px 24px;

  .empty__title {
    font-size: 14.5px;
  }

  .empty__desc {
    max-width: 400px;
    line-height: 1.85;
  }
}

.empty__actions {
  display: flex;
  gap: 8px;
  margin-top: 4px;
}

.empty__hint {
  font-size: 10.5px;
  color: var(--muted-2);
  margin-top: 2px;
}

.sk {
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
  border-radius: 4px;

  &--ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
  }

  &--line {
    height: 10px;
    width: 86%;
  }

  &--short {
    width: 48%;
  }
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
</style>
