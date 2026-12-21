<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import AppIcon from '@/components/base/AppIcon.vue'
import { getViewer } from '@/components/viewer'
import { useReaderStore } from '@/stores/reader'
import { docIcon, docTypeLabel, formatDuration, formatSize, formatTime, statusClass, statusText } from '@/utils/doc'
import type { ReaderAnchor } from '@/types/models'

const route = useRoute()
const router = useRouter()
const reader = useReaderStore()
const { doc, content, loading, error } = storeToRefs(reader)

const docId = computed(() => Number(route.params.id))

watch(
  docId,
  (id) => {
    if (Number.isFinite(id) && id > 0) void reader.load(id)
  },
  { immediate: true },
)

onBeforeUnmount(() => reader.reset())

/** 查看器由文档类型决定，页面本身不认识任何具体类型 */
const viewer = computed(() => (doc.value ? getViewer(doc.value.type) : undefined))

/** 从 URL 读定位参数：?page=2 或 ?t=148（秒） */
const anchor = computed<ReaderAnchor>(() => {
  const p = route.query.page
  const t = route.query.t
  return {
    page: typeof p === 'string' && p ? Number(p) : undefined,
    timeMs: typeof t === 'string' && t ? Number(t) * 1000 : undefined,
  }
})

/** 查看器内部跳转同步回 URL，便于分享与刷新恢复 */
function onLocate(payload: { page?: number; timeMs?: number }) {
  const query = { ...route.query }
  if (payload.page != null) {
    query.page = String(payload.page)
    delete query.t
  }
  if (payload.timeMs != null) {
    // 保留毫秒精度（用小数秒）：取整到秒会让「点段定位」回跳时被锚点 watcher 拉回 0
    query.t = String(Math.round(payload.timeMs) / 1000)
    delete query.page
  }
  void router.replace({ query })
}

function goBack() {
  void router.push('/docs')
}
</script>

<template>
  <div class="reader">
    <header class="reader__bar">
      <button class="icon-btn" title="返回文档库" @click="goBack">
        <AppIcon name="chevron-left" :size="16" />
      </button>

      <div v-if="doc" class="reader__meta">
        <div class="reader__ico" :class="'reader__ico--' + doc.type.toLowerCase()">
          <AppIcon :name="docIcon(doc.type)" :size="14" />
        </div>
        <div class="reader__titles">
          <div class="reader__name">{{ doc.title }}</div>
          <div class="reader__sub">
            <span>{{ docTypeLabel(doc.type) }}</span>
            <span v-if="doc.type === 'AUDIO' && doc.durationSec">{{ formatDuration(doc.durationSec * 1000) }}</span>
            <span v-else-if="doc.pageCount">{{ doc.pageCount }} 页</span>
            <span v-if="doc.sizeBytes">{{ formatSize(doc.sizeBytes) }}</span>
            <span v-if="doc.updatedAt" class="reader__sub-time">{{ formatTime(doc.updatedAt) }}</span>
          </div>
        </div>
      </div>

      <div class="reader__right">
        <span v-if="doc" class="badge" :class="'badge--' + statusClass(doc)">
          {{ statusText(doc) }}
        </span>
        <span v-if="viewer" class="reader__type">{{ viewer.label }}</span>
      </div>
    </header>

    <div class="reader__body">
      <div v-if="loading" class="reader__state">
        <div class="spinner" />
        <span>正在打开文档…</span>
      </div>

      <div v-else-if="error" class="reader__state reader__state--error">
        <AppIcon name="alert" :size="26" />
        <div class="reader__err-title">打不开这份文档</div>
        <div class="reader__err-desc">{{ error }}</div>
        <div class="reader__err-actions">
          <button class="btn btn--sm" @click="reader.reload()">重试</button>
          <button class="btn btn--sm" @click="goBack">返回文档库</button>
        </div>
      </div>

      <div v-else-if="doc && !viewer" class="reader__state">
        <AppIcon name="help" :size="26" />
        <div class="reader__err-title">暂不支持 {{ docTypeLabel(doc.type) }} 类型</div>
        <div class="reader__err-desc">
          这种类型还没有对应的查看器。在 <code>components/viewer/index.ts</code> 里注册一个即可支持。
        </div>
      </div>

      <component
        :is="viewer!.component"
        v-else-if="viewer && content"
        :key="doc!.id"
        :content="content"
        :anchor="anchor"
        :format="doc!.format"
        @locate="onLocate"
      />
    </div>
  </div>
</template>

<style scoped lang="scss">
.reader {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__bar {
    flex: 0 0 48px;
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 0 12px;
    border-bottom: 1px solid var(--line);
    background: var(--card);
  }

  &__meta {
    display: flex;
    align-items: center;
    gap: 9px;
    min-width: 0;
  }

  &__ico {
    width: 26px;
    height: 26px;
    border-radius: 7px;
    display: grid;
    place-items: center;
    flex: 0 0 26px;
    background: var(--red-soft);
    color: var(--red);

    &--audio {
      background: var(--blue-soft);
      color: var(--blue);
    }
    &--pptx {
      background: var(--amber-soft);
      color: var(--amber);
    }
    &--image {
      background: var(--blue-soft);
      color: var(--blue);
    }
    &--markdown {
      background: var(--green-soft);
      color: var(--green);
    }
  }

  &__titles {
    min-width: 0;
  }

  &__name {
    font-size: 12.5px;
    font-weight: 650;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    max-width: 420px;
  }

  &__sub {
    display: flex;
    gap: 8px;
    font-size: 10.5px;
    color: var(--muted);
  }

  &__right {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 8px;
  }

  &__type {
    font-size: 10.5px;
    color: var(--muted);
    border: 1px solid var(--line-2);
    border-radius: 20px;
    padding: 2px 9px;
  }

  &__body {
    flex: 1;
    min-height: 0;
    display: flex;
    flex-direction: column;
  }

  &__state {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 10px;
    color: var(--muted);
    font-size: 12.5px;

    &--error {
      color: var(--red);
    }
  }

  &__err-title {
    font-size: 14px;
    font-weight: 650;
    color: var(--text);
  }

  &__err-desc {
    font-size: 12px;
    color: var(--muted);
    max-width: 440px;
    text-align: center;
    line-height: 1.8;
  }

  &__err-actions {
    display: flex;
    gap: 8px;
    margin-top: 4px;
  }
}

code {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  background: var(--sunken);
  padding: 1px 5px;
  border-radius: 4px;
}

.icon-btn {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: var(--r-sm);
  background: none;
  color: var(--text-2);
  cursor: pointer;

  &:hover {
    background: var(--hover-bg);
    color: var(--text);
  }
}

.spinner {
  width: 22px;
  height: 22px;
  border: 2px solid var(--line-2);
  border-top-color: var(--primary);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* 手机：标题、状态与类型徽标挤在一行时不能互相压住——子信息省略而不是顶到右边，
   时间用短格式且窄屏隐藏；返回键撑到 44 触控尺寸 */
@media (max-width: 767.98px) {
  .reader {
    &__bar {
      gap: 6px;
      padding: 0 8px;
    }

    &__meta {
      flex: 1;
      min-width: 0;
      gap: 7px;
    }

    &__ico {
      width: 24px;
      height: 24px;
      flex-basis: 24px;
    }

    &__titles {
      flex: 1;
      min-width: 0;
    }

    &__name {
      font-size: 13px;
      max-width: 100%;
    }

    &__sub {
      gap: 6px;
      overflow: hidden;
      white-space: nowrap;
      text-overflow: ellipsis;
      line-height: 1.4;

      > span {
        flex: 0 0 auto;
      }

      &-time {
        display: none;
      }
    }

    &__right {
      gap: 4px;
      flex: 0 0 auto;
    }

    &__type {
      padding: 2px 7px;
      font-size: 10px;
      white-space: nowrap;
    }

    &__err-actions {
      flex-wrap: wrap;
      justify-content: center;
    }
  }

  .icon-btn {
    width: var(--tap, 44px);
    height: var(--tap, 44px);
    flex: 0 0 auto;
  }
}
</style>
