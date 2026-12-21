<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { conceptApi, type ConceptStat } from '@/api/modules/concept'
import { asrModeApi, ocrModeApi } from '@/api/modules/misc'
import { transcribeAudio } from '@/utils/localAsr'
import { ocrImage } from '@/utils/localOcr'
import { canUseCamera, canUseMicrophone } from '@/utils/mediaCapture'
import CaptureDialog from '@/components/media/CaptureDialog.vue'
import { useAsync } from '@/composables/useAsync'
import { useDocFilters } from '@/composables/useDocFilters'
import { docIcon, docKind, docMeta, formatSize, formatTime, statusClass, statusText } from '@/utils/doc'
import { errorText, toast } from '@/utils/feedback'
import type { Course, DocSortKey, DocStatus, DocType, DocumentItem } from '@/types/models'

const route = useRoute()
const router = useRouter()

/* ---------------- 筛选状态（与侧栏共享） ---------------- */
const { query, setQuery, clearAll, hasFilter } = useDocFilters()

const {
  data: pageData,
  loading,
  error,
  reload,
} = useAsync(() => documentApi.list(query.value), {
  records: [] as DocumentItem[],
  total: 0,
  page: 1,
  size: 12,
})

watch(
  () => route.query,
  () => {
    void reload()
  },
  { deep: true },
)

/* ---------------- 类型筛选 ---------------- */
const TABS: { label: string; type?: DocType }[] = [
  { label: '全部' },
  { label: 'PDF', type: 'PDF' },
  { label: '录音', type: 'AUDIO' },
  { label: '课件', type: 'PPTX' },
  { label: '文档', type: 'DOCX' },
  { label: '图片', type: 'IMAGE' },
]

const activeTab = computed(() => {
  const t = query.value.type
  return TABS.find((x) => x.type === t)?.label ?? '全部'
})

function pickTab(label: string) {
  const tab = TABS.find((t) => t.label === label)
  setQuery({ type: tab?.type })
}

/* ---------------- 课程 / 概念 / 状态 ---------------- */
const { data: courses } = useAsync<Course[]>(() => documentApi.courses(), [])
/** 概念列表：用于“按概念筛选”的下拉（来自知识块概念标签统计） */
const { data: concepts, reload: reloadConcepts } = useAsync<ConceptStat[]>(
  () => conceptApi.list(160),
  [],
)

const STATUS_OPTIONS: { value: DocStatus; label: string }[] = [
  { value: 'READY', label: '就绪' },
  { value: 'PARSING', label: '解析中' },
  { value: 'EMBEDDING', label: '向量化中' },
  { value: 'FAILED', label: '失败' },
]

const SORT_OPTIONS: { value: DocSortKey; label: string }[] = [
  { value: 'updated', label: '按更新时间' },
  { value: 'name', label: '按名称' },
  { value: 'size', label: '按体积' },
]

/* ---------------- 搜索（防抖写入 query） ---------------- */
const keywordInput = ref(query.value.keyword ?? '')
let searchTimer: number | null = null

watch(keywordInput, (v) => {
  if (searchTimer) window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    if (v.trim() !== (query.value.keyword ?? '')) setQuery({ q: v.trim() || undefined })
  }, 320)
})

// query 被外部（侧栏）改动时，同步回输入框
watch(
  () => query.value.keyword,
  (k) => {
    if ((k ?? '') !== keywordInput.value.trim()) keywordInput.value = k ?? ''
  },
)

/* ---------------- 视图模式 ---------------- */
type ViewMode = 'grid' | 'list'
const viewMode = ref<ViewMode>((localStorage.getItem('la-docs-view') as ViewMode) || 'grid')

function setView(v: ViewMode) {
  viewMode.value = v
  localStorage.setItem('la-docs-view', v)
}

/* ---------------- 上传 ---------------- */
const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const uploadPercent = ref(0)
/** 当前阶段：本地模式下的音频/图片先在浏览器识别，再上传文本 */
const uploadStage = ref<'asr' | 'ocr' | 'upload' | null>(null)
/** 录音/拍照弹窗（HTTPS 安全上下文才提供 getUserMedia；能力检测放模块级常量即可） */
const captureMode = ref<'voice' | 'camera' | null>(null)
const canRecord = canUseMicrophone()
const canShoot = canUseCamera()
const AUDIO_RE = /\.(mp3|wav|m4a)$/i
const IMAGE_RE = /\.(png|jpe?g|webp)$/i

function triggerUpload() {
  if (uploading.value) return
  fileInput.value?.click()
}

async function onFilePicked(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) await processFile(file)
}

/** 录音/拍照弹窗采集完成：和选文件走同一条上传链路 */
function onCaptured(file: File) {
  captureMode.value = null
  void processFile(file)
}

/** 所有来源（选文件 / 录音 / 拍照）共用的上传流程：本地转写或 OCR 后上传 */
async function processFile(file: File) {
  uploading.value = true
  uploadPercent.value = 0
  uploadStage.value = null
  try {
    let toUpload = file
    let preTranscript: string | undefined
    if (AUDIO_RE.test(file.name)) {
      // 取不到模式就按云端走：服务端会用自己的 ASR 端点
      const mode = await asrModeApi.get().then((r) => r.mode).catch(() => 'cloud' as const)
      if (mode === 'local') {
        uploadStage.value = 'asr'
        const result = await transcribeAudio(file, (p) => {
          if (p.stage === 'download') uploadPercent.value = p.percent
        })
        if (!result.text.trim()) throw new Error('本地转写没有识别出文本')
        // 原音频照样上传，转写分段带毫秒时间戳随表单提交：
        // 服务端把它们写进 chunk 的 audio_start_ms/end_ms，证据锚点才能落到真实的录音时间点
        preTranscript = JSON.stringify({
          durationMs: result.durationMs,
          segments: result.segments,
        })
        toast.success(`《${file.name}》已在本地转写，共 ${result.segments.length} 段`)
      }
    } else if (IMAGE_RE.test(file.name)) {
      // 取不到模式就按云端走：服务端会用自己的 OCR 端点
      const mode = await ocrModeApi.get().then((r) => r.mode).catch(() => 'cloud' as const)
      if (mode === 'local') {
        uploadStage.value = 'ocr'
        const text = await ocrImage(file, (p) => {
          uploadPercent.value = p
        })
        if (!text.trim()) throw new Error('本地 OCR 没有识别出文字')
        toUpload = new File([text], `${file.name.replace(/\.[^.]+$/, '')}.txt`, {
          type: 'text/plain',
        })
        toast.success(`《${file.name}》已在本地识别为文本`)
      }
    }

    uploadStage.value = 'upload'
    uploadPercent.value = 0
    const created = await documentApi.upload(toUpload, {
      onProgress: (p) => {
        uploadPercent.value = p
      },
      transcript: preTranscript,
      // 当前文档库正筛选着某门课程时，新上传的资料直接归入这门课程
      courseId: query.value.courseId,
    })
    toast.success(`《${file.name}》已上传，正在解析`)
    await reload()

    // 解析是异步的，轮询直到出结果。最多等 45 秒
    await pollParse(created.id)
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    uploading.value = false
    uploadPercent.value = 0
    uploadStage.value = null
  }
}

/** 轮询文档解析状态 */
async function pollParse(docId: number) {
  const started = Date.now()
  const TIMEOUT = 45_000
  const INTERVAL = 1500

  while (Date.now() - started < TIMEOUT) {
    await new Promise((r) => setTimeout(r, INTERVAL))
    try {
      const d = await documentApi.get(docId)
      if (d.status === 'READY') {
        toast.success(`解析完成，切出 ${d.chunkCount ?? 0} 个知识块`)
        // 新资料解析完会抽出概念标签，概念筛选下拉跟着刷新
        void reloadConcepts()
        return
      }
      if (d.status === 'FAILED') {
        toast.error(d.errorMessage || '解析失败，可以点重试')
        return
      }
    } catch {
      // 单次查询失败继续等，不打断
    }
  }
  toast.info('解析还在进行，稍后刷新看看')
}

/* ---------------- 卡片操作 ---------------- */
const busyId = ref<number | null>(null)

async function onRetry(d: DocumentItem) {
  if (busyId.value != null) return
  busyId.value = d.id
  try {
    await documentApi.retry(d.id)
    toast.success('已提交重新解析')
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    busyId.value = null
  }
}

/**
 * 收藏 / 取消收藏。
 *
 * <p>不走 busyId：那颗星标在卡片右上角，禁用整张卡片的操作按钮会让旁边
 * 的删除也点不动，反而误事。改成乐观更新——先翻转本地状态，失败再翻回来。
 */
async function onToggleFavorite(d: DocumentItem) {
  const next = !d.favorited
  d.favorited = next
  try {
    if (next) {
      await documentApi.favorite(d.id)
    } else {
      await documentApi.unfavorite(d.id)
    }
  } catch (e) {
    d.favorited = !next
    toast.error(errorText(e))
  }
}

async function onRemove(d: DocumentItem) {
  if (busyId.value != null) return
  if (!window.confirm(`确定删除《${d.title}》？`)) return
  busyId.value = d.id
  try {
    await documentApi.remove(d.id)
    toast.success('已删除')
    await reload()
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    busyId.value = null
  }
}

function openDoc(d: DocumentItem) {
  void router.push(`/docs/${d.id}`)
}

/* ---------------- 分页 ---------------- */
const totalPages = computed(() =>
  Math.max(1, Math.ceil(pageData.value.total / (pageData.value.size || 12))),
)

function goPage(p: number) {
  if (p < 1 || p > totalPages.value) return
  setQuery({ page: String(p) })
}

function resetAll() {
  clearAll()
  keywordInput.value = ''
}
</script>

<template>
  <div>
    <CaptureDialog
      v-if="captureMode"
      :mode="captureMode"
      @close="captureMode = null"
      @captured="onCaptured"
    />
    <div class="page-head">
      <div>
        <h1 class="page-head__title">文档库</h1>
        <p class="page-head__sub">
          共 {{ pageData.total }} 份<template v-if="hasFilter"> · 已筛选</template>
        </p>
      </div>
      <div class="page-head__actions">
        <select
          class="sel"
          :value="query.sort"
          @change="setQuery({ sort: ($event.target as HTMLSelectElement).value })"
        >
          <option v-for="s in SORT_OPTIONS" :key="s.value" :value="s.value">{{ s.label }}</option>
        </select>

        <div class="seg">
          <button :class="{ 'is-active': viewMode === 'grid' }" title="网格" @click="setView('grid')">
            <AppIcon name="menu" :size="13" />
          </button>
          <button :class="{ 'is-active': viewMode === 'list' }" title="列表" @click="setView('list')">
            <AppIcon name="docs" :size="13" />
          </button>
        </div>

        <button
          v-if="canRecord"
          class="btn btn--icon"
          :disabled="uploading"
          title="录音并上传"
          aria-label="录音并上传"
          @click="captureMode = 'voice'"
        >
          <AppIcon name="microphone" :size="15" />
        </button>
        <button
          v-if="canShoot"
          class="btn btn--icon"
          :disabled="uploading"
          title="拍照上传"
          aria-label="拍照上传"
          @click="captureMode = 'camera'"
        >
          <AppIcon name="image" :size="15" />
        </button>

        <button class="btn btn--primary" :disabled="uploading" @click="triggerUpload">
          <AppIcon name="upload" :size="14" />
          {{
            uploadStage === 'asr'
              ? `本地转写 ${uploadPercent}%`
              : uploadStage === 'ocr'
                ? `本地识别 ${uploadPercent}%`
                : uploading
                  ? `上传中 ${uploadPercent}%`
                  : '上传资料'
          }}
        </button>
        <input ref="fileInput" type="file" class="hidden-input" @change="onFilePicked" />
      </div>
    </div>

    <div class="filters">
      <div class="filters__tabs">
        <button
          v-for="t in TABS"
          :key="t.label"
          class="tab"
          :class="{ 'is-active': activeTab === t.label }"
          @click="pickTab(t.label)"
        >
          {{ t.label }}
        </button>
      </div>

      <select
        class="sel"
        :value="query.courseId ?? ''"
        @change="setQuery({ course: ($event.target as HTMLSelectElement).value || undefined })"
      >
        <option value="">全部课程</option>
        <option v-for="c in courses" :key="c.id" :value="c.id">{{ c.name }}（{{ c.docCount }}）</option>
      </select>

      <select
        class="sel"
        :value="query.concept ?? ''"
        title="按概念筛选：列出知识块里出现该概念的文档"
        @change="setQuery({ concept: ($event.target as HTMLSelectElement).value || undefined })"
      >
        <option value="">全部概念</option>
        <option v-if="query.concept && !concepts.some((c) => c.concept === query.concept)" :value="query.concept">
          {{ query.concept }}
        </option>
        <option v-for="c in concepts" :key="c.concept" :value="c.concept">
          {{ c.concept }}（{{ c.docCount }} 份）
        </option>
      </select>

      <select
        class="sel"
        :value="query.status ?? ''"
        @change="setQuery({ status: ($event.target as HTMLSelectElement).value || undefined })"
      >
        <option value="">全部状态</option>
        <option v-for="s in STATUS_OPTIONS" :key="s.value" :value="s.value">{{ s.label }}</option>
      </select>

      <div class="search">
        <AppIcon name="search" :size="13" />
        <input v-model="keywordInput" placeholder="搜索文件名…" />
      </div>

      <button v-if="hasFilter" class="btn btn--sm" @click="resetAll">清空筛选</button>
    </div>

    <div v-if="error" class="card">
      <div class="empty">
        <div class="empty__ico"><AppIcon name="alert" :size="24" /></div>
        <div class="empty__title">加载失败</div>
        <div class="empty__desc">{{ error }}</div>
        <button class="btn" @click="reload()">重试</button>
      </div>
    </div>

    <div v-else-if="loading" :class="viewMode === 'grid' ? 'grid' : 'list'">
      <div v-for="i in 8" :key="i" :class="viewMode === 'grid' ? 'doc doc--skeleton' : 'row row--skeleton'">
        <div class="sk sk--ico" />
        <div class="sk-lines">
          <div class="sk sk--line" />
          <div class="sk sk--line sk--short" />
        </div>
      </div>
    </div>

    <div v-else-if="!pageData.records.length" class="card">
      <div v-if="hasFilter" class="empty">
        <div class="empty__ico"><AppIcon name="search" :size="24" /></div>
        <div class="empty__title">没有匹配的文档</div>
        <div class="empty__desc">换个关键词，或清掉筛选条件试试。</div>
        <button class="btn" @click="resetAll">清空筛选</button>
      </div>

      <div v-else class="empty empty--lg">
        <div class="empty__ico"><AppIcon name="upload" :size="24" /></div>
        <div class="empty__title">还没有任何资料</div>
        <div class="empty__desc">
          上传课件、课堂录音或板书照片。AI 会把它们整理成一份<br />
          每个结论都能点回原文的笔记。
        </div>
        <div class="empty__actions">
          <button class="btn btn--primary" @click="triggerUpload">
            <AppIcon name="upload" :size="14" />上传第一份资料
          </button>
          <RouterLink to="/chat" class="btn">直接用 AI 提问</RouterLink>
        </div>
        <div class="empty__hint">支持 PDF / PPTX / DOCX / 图片 / 音频，单份最大 100MB</div>
      </div>
    </div>

    <template v-else>
      <div v-if="viewMode === 'grid'" class="grid">
        <article v-for="d in pageData.records" :key="d.id" class="doc" @click="openDoc(d)">
          <div class="doc__top">
            <div class="doc__ico" :class="'doc__ico--' + docKind(d.type)">
              <AppIcon :name="docIcon(d.type)" :size="15" />
            </div>
            <div class="doc__top-right">
              <button
                class="fav"
                :class="{ 'is-on': d.favorited }"
                :title="d.favorited ? '取消收藏' : '收藏'"
                @click.stop="onToggleFavorite(d)"
              >
                <AppIcon name="star" :size="13" />
              </button>
              <span class="badge" :class="'badge--' + statusClass(d)">{{ statusText(d) }}</span>
            </div>
          </div>

          <div class="doc__name">{{ d.title }}</div>

          <div v-if="d.progress != null && d.status !== 'READY'" class="doc__bar">
            <i :style="{ width: d.progress + '%' }" />
          </div>

          <div class="doc__foot">
            <span>{{ docMeta(d) }}</span>
            <span>{{ formatSize(d.sizeBytes) }}</span>
            <span class="doc__time">{{ formatTime(d.updatedAt) }}</span>
          </div>

          <div class="doc__ops" @click.stop>
            <button
              v-if="d.status === 'FAILED'"
              class="op"
              :disabled="busyId === d.id"
              title="重新解析"
              @click="onRetry(d)"
            >
              <AppIcon name="refresh" :size="13" />
            </button>
            <button class="op op--danger" :disabled="busyId === d.id" title="删除" @click="onRemove(d)">
              <AppIcon name="x" :size="13" />
            </button>
          </div>
        </article>
      </div>

      <div v-else class="card">
        <div class="list">
          <div v-for="d in pageData.records" :key="d.id" class="row" @click="openDoc(d)">
            <div class="row__ico" :class="'row__ico--' + docKind(d.type)">
              <AppIcon :name="docIcon(d.type)" :size="15" />
            </div>
            <div class="row__main">
              <div class="row__name">{{ d.title }}</div>
              <div class="row__meta">
                <span>{{ docMeta(d) }}</span>
                <span>{{ formatSize(d.sizeBytes) }}</span>
                <span>{{ formatTime(d.updatedAt) }}</span>
              </div>
            </div>
            <div class="row__right" @click.stop>
              <button
                class="fav"
                :class="{ 'is-on': d.favorited }"
                :title="d.favorited ? '取消收藏' : '收藏'"
                @click.stop="onToggleFavorite(d)"
              >
                <AppIcon name="star" :size="13" />
              </button>
              <span class="badge" :class="'badge--' + statusClass(d)">{{ statusText(d) }}</span>
              <button
                v-if="d.status === 'FAILED'"
                class="op"
                :disabled="busyId === d.id"
                @click="onRetry(d)"
              >
                <AppIcon name="refresh" :size="13" />
              </button>
              <button class="op op--danger" :disabled="busyId === d.id" @click="onRemove(d)">
                <AppIcon name="x" :size="13" />
              </button>
            </div>
          </div>
        </div>
      </div>

      <div class="pager">
        <span class="pager__info">
          共 {{ pageData.total }} 份 · 第 {{ pageData.page }} / {{ totalPages }} 页
        </span>
        <div class="pager__actions">
          <select class="sel sel--sm" :value="String(pageData.size)" @change="setQuery({ size: ($event.target as HTMLSelectElement).value })">
            <option value="12">每页 12</option>
            <option value="24">每页 24</option>
            <option value="48">每页 48</option>
          </select>
          <button class="btn btn--sm" :disabled="pageData.page <= 1" @click="goPage(pageData.page - 1)">
            上一页
          </button>
          <button
            class="btn btn--sm"
            :disabled="pageData.page >= totalPages"
            @click="goPage(pageData.page + 1)"
          >
            下一页
          </button>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped lang="scss">
.hidden-input {
  display: none;
}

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

  &:focus {
    outline: none;
    border-color: var(--primary);
  }

  &--sm {
    height: 26px;
    font-size: 11.5px;
  }
}

.seg {
  display: flex;
  border: 1px solid var(--line-2);
  border-radius: var(--r-sm);
  overflow: hidden;
  height: 28px;

  button {
    width: 30px;
    display: grid;
    place-items: center;
    border: none;
    background: var(--card);
    color: var(--muted);
    cursor: pointer;

    &.is-active {
      background: var(--primary-soft);
      color: var(--primary);
    }
  }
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
  grid-template-columns: repeat(auto-fill, minmax(196px, 1fr));
  gap: 12px;
}

/* 收藏星标：默认灰色描边，收藏后变主色并加粗——图标集是线性无填充的，
   靠 stroke-width 区分实心感比加 fill 属性侵入更小 */
.fav {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--muted-2);
  cursor: pointer;
  transition: 0.14s;

  &:hover {
    background: var(--hover-bg);
    color: var(--primary);
  }

  &.is-on {
    color: var(--primary);

    :deep(svg) {
      stroke-width: 2.6;
    }
  }
}

.doc {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  min-height: 138px;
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
    flex-direction: row;
    align-items: center;
    gap: 10px;
    min-height: 72px;
  }

  &__top {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 6px;
  }

  &__top-right {
    display: flex;
    align-items: center;
    gap: 4px;
    margin-left: auto;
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
    gap: 6px;
    font-size: 10.5px;
    color: var(--muted);
    overflow: hidden;
    white-space: nowrap;
  }

  &__time {
    margin-left: auto;
    color: var(--muted-2);
  }

  &__ops {
    position: absolute;
    top: 8px;
    right: 8px;
    display: flex;
    gap: 4px;
    opacity: 0;
    transition: opacity 0.14s;
  }

  &:hover &__ops {
    opacity: 1;
  }
}

.op {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 6px;
  background: var(--card);
  color: var(--text-2);
  cursor: pointer;
  transition: 0.14s;

  &:hover:not(:disabled) {
    background: var(--hover-bg);
    color: var(--text);
  }

  &--danger:hover:not(:disabled) {
    background: var(--red-soft);
    border-color: var(--red-soft);
    color: var(--red);
  }

  &:disabled {
    opacity: 0.5;
    cursor: wait;
  }
}

.list {
  display: flex;
  flex-direction: column;
}

.row {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 54px;
  padding: 0 14px;
  border-bottom: 1px solid var(--line);
  cursor: pointer;

  &:last-child {
    border-bottom: none;
  }

  &:not(.row--skeleton):hover {
    background: var(--hover-bg);
  }

  &--skeleton {
    pointer-events: none;
    cursor: default;
    border: 1px solid var(--line);
    border-radius: var(--r);
    background: var(--card);
  }

  &__ico {
    width: 28px;
    height: 28px;
    border-radius: 7px;
    display: grid;
    place-items: center;
    flex: 0 0 28px;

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

  &__main {
    min-width: 0;
    flex: 1;
  }

  &__name {
    font-size: 12.5px;
    font-weight: 550;
    color: var(--text);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__meta {
    font-size: 11px;
    color: var(--muted);
    display: flex;
    gap: 8px;
  }

  &__right {
    display: flex;
    align-items: center;
    gap: 6px;
    flex: 0 0 auto;
  }
}

.list-sk {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pager {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
  font-size: 12px;
  color: var(--muted);

  &__info {
    color: var(--muted);
  }

  &__actions {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 6px;
  }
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
    flex: 0 0 28px;
  }

  &--line {
    height: 10px;
    width: 64%;
  }

  &--short {
    width: 38%;
    margin-top: 6px;
  }
}

.sk-lines {
  flex: 1;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
@media (max-width: 767.98px) {
  .doc {
    min-height: 104px;
    gap: 5px;
    padding: 11px;
  }
}
</style>
