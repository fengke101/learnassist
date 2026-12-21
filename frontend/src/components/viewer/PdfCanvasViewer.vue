<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
// pdfjs-dist 6.x 的现代构建直接调用 ES2025 的 Uint8Array.prototype.toHex，
// 手机浏览器内核稍旧就报 "a.toHex is not a function"；legacy 构建内置 core-js polyfill。
// @ts-ignore 类型包只覆盖主入口，legacy 构建运行时导出同构
import * as pdfjsLib from 'pdfjs-dist/legacy/build/pdf.mjs'
// @ts-ignore
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?url'
import { documentApi } from '@/api/modules/document'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

// worker 必须单独指定，否则 pdf.js 在主线程解析，几十页的卷子会直接卡住界面
pdfjsLib.GlobalWorkerOptions.workerSrc = workerUrl

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { page: number }): void }>()

const scale = ref(1.25)
const loading = ref(true)
const error = ref('')
const fallback = ref(false)
const total = ref(0)
const idx = ref(0)
const scrollEl = ref<HTMLElement | null>(null)
const pageEls = ref<Record<number, HTMLElement | null>>({})
const canvases = ref<Record<number, HTMLCanvasElement | null>>({})

/** pdf.js 的 PDFDocumentProxy 没有稳定类型导出，这里按用到的成员收窄 */
interface PdfDoc {
  numPages: number
  getPage(n: number): Promise<{ getViewport(p: { scale: number }): { width: number; height: number }; render(p: { canvas: HTMLCanvasElement; viewport: unknown }): { promise: Promise<void> } }>
  destroy(): Promise<void>
}
let pdf: PdfDoc | null = null
let rendering = false

const allBlocks = computed(() => props.content.pages.flatMap((p) => p.blocks))

function setPageEl(n: number, el: Element | null) {
  pageEls.value[n] = el as HTMLElement | null
}
function setCanvas(n: number, el: Element | null) {
  canvases.value[n] = el as HTMLCanvasElement | null
}

async function renderAll() {
  if (!pdf || rendering) return
  rendering = true
  try {
    for (let n = 1; n <= total.value; n++) {
      const canvas = canvases.value[n]
      if (!canvas) continue
      try {
        const page = await pdf.getPage(n)
        const viewport = page.getViewport({ scale: scale.value })
        canvas.width = viewport.width
        canvas.height = viewport.height
        await page.render({ canvas, viewport }).promise
      } catch (e) {
        console.warn('[pdf] 第', n, '页渲染失败', e)
      }
    }
  } finally {
    rendering = false
  }
}

async function load() {
  loading.value = true
  error.value = ''
  fallback.value = false
  total.value = 0
  idx.value = 0
  try {
    const blob = await documentApi.rawBlob(props.content.docId)
    const buf = await blob.arrayBuffer()
    pdf = (await pdfjsLib.getDocument({ data: buf }).promise) as unknown as PdfDoc
    total.value = pdf.numPages
    loading.value = false
    await nextTick()
    await renderAll()
    // watch 只在 anchor 变化时触发，首次带 ?page=N 进来是拿不到通知的，
    // 所以渲染完主动定位一次
    applyAnchor(false)
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
    loading.value = false
  }
}

watch(() => props.content.docId, () => void load(), { immediate: true })

watch(scale, async () => {
  await nextTick()
  await renderAll()
})

onBeforeUnmount(() => {
  void pdf?.destroy()
  pdf = null
})

function scrollToPage(n: number, smooth = true) {
  const el = pageEls.value[n]
  if (!el) return
  el.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'start' })
}

/**
 * anchor 里带的是原文页码（pageNo），不是第几页。
 *
 * <p>从 PDF 第 37 页切出来的文档，它的三页 pageNo 是 37/38/39，
 * 直接拿去当页序号会跳到不存在的页，所以要回 content.pages 里换一次。
 */
function pageNoAt(index: number): number {
  return props.content.pages[index]?.pageNo ?? index + 1
}

function indexOfPageNo(pageNo: number): number {
  const i = props.content.pages.findIndex((p) => p.pageNo === pageNo)
  return i >= 0 ? i : Math.min(Math.max(1, pageNo), total.value) - 1
}

function applyAnchor(smooth = true) {
  const p = props.anchor?.page
  if (!p || !total.value) return
  const i = indexOfPageNo(p)
  idx.value = i
  scrollToPage(i + 1, smooth)
}

watch(
  () => props.anchor?.page,
  async (p) => {
    if (!p || !total.value) return
    await nextTick()
    applyAnchor()
  },
)

function go(delta: number) {
  const next = Math.min(Math.max(0, idx.value + delta), total.value - 1)
  if (next === idx.value) return
  idx.value = next
  scrollToPage(next + 1)
  emit('locate', { page: pageNoAt(next) })
}

/** 手动滚动时让页码跟着走 */
let raf = 0
function onScroll() {
  if (raf) return
  raf = requestAnimationFrame(() => {
    raf = 0
    const box = scrollEl.value
    if (!box) return
    const top = box.getBoundingClientRect().top
    let best = 0
    let bestDist = Number.POSITIVE_INFINITY
    for (let n = 1; n <= total.value; n++) {
      const el = pageEls.value[n]
      if (!el) continue
      const d = Math.abs(el.getBoundingClientRect().top - top)
      if (d < bestDist) {
        bestDist = d
        best = n - 1
      }
    }
    idx.value = best
  })
}
</script>

<template>
  <div class="pdfc">
    <div class="pdfc__bar">
      <button class="tbtn" :disabled="idx <= 0 || fallback" @click="go(-1)">‹ 上一页</button>
      <span class="pdfc__pager">{{ idx + 1 }} / {{ total || 1 }}</span>
      <button class="tbtn" :disabled="idx >= total - 1 || fallback" @click="go(1)">下一页 ›</button>

      <div class="vsep" />
      <button class="tbtn" :disabled="fallback" @click="scale = Math.max(0.7, +(scale - 0.15).toFixed(2))">−</button>
      <span class="pdfc__scale">{{ Math.round(scale * 100) }}%</span>
      <button class="tbtn" :disabled="fallback" @click="scale = Math.min(3, +(scale + 0.15).toFixed(2))">+</button>

      <span class="pdfc__tag">原版</span>
    </div>

    <div ref="scrollEl" class="pdfc__scroll" @scroll.passive="onScroll">
      <div v-if="loading" class="pdfc__state">正在渲染原始 PDF…</div>

      <div v-else-if="error && !fallback" class="pdfc__state pdfc__state--err">
        <div>原文件渲染失败：{{ error }}</div>
        <button class="tbtn" @click="fallback = true">改用文本模式查看</button>
      </div>

      <div v-else-if="fallback" class="pdfc__fallback">
        <article class="paper">
          <ContentBlocks :blocks="allBlocks" />
        </article>
      </div>

      <div v-else class="pdfc__pages">
        <div
          v-for="n in total"
          :key="n"
          :ref="(el) => setPageEl(n, el as Element | null)"
          class="pdfc__page"
        >
          <canvas :ref="(el) => setCanvas(n, el as Element | null)" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.pdfc {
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

  &__pager,
  &__scale {
    font-size: 11.5px;
    color: var(--muted);
    min-width: 52px;
    text-align: center;
    font-variant-numeric: tabular-nums;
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
    display: flex;
    flex-direction: column;
    gap: 12px;
    align-items: center;

    &--err {
      color: #a8352e;
    }
  }

  &__pages {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 20px;
  }

  &__page {
    background: #fff;
    border: 1px solid #e6e0d6;
    box-shadow: 0 1px 4px rgba(44, 40, 37, 0.08);
    line-height: 0;

    canvas {
      display: block;
      max-width: 100%;
      height: auto;
    }
  }

  &__fallback {
    max-width: 680px;
    margin: 0 auto;
  }
}

.paper {
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 2px;
  box-shadow: 0 1px 4px rgba(44, 40, 37, 0.08);
  padding: 38px 44px 34px;
}

.tbtn {
  height: 26px;
  padding: 0 9px;
  border: 1px solid var(--line-2);
  border-radius: 5px;
  background: var(--card);
  color: var(--text-2);
  font-size: 11.5px;
  font-family: inherit;
  cursor: pointer;
  white-space: nowrap;

  &:hover:not(:disabled) {
    background: var(--hover-bg);
    color: var(--text);
  }

  &:disabled {
    opacity: 0.45;
    cursor: not-allowed;
  }
}

.vsep {
  width: 1px;
  height: 16px;
  background: var(--line-2);
  margin: 0 2px;
}

/* 手机：工具栏允许换行、按钮撑到可点尺寸，页面区少留边让正文尽量宽 */
@media (max-width: 767.98px) {
  .pdfc {
    &__bar {
      flex: 0 0 auto;
      min-height: 44px;
      flex-wrap: wrap;
      gap: 5px;
      padding: 6px 8px;
    }

    &__pager,
    &__scale {
      min-width: 40px;
    }

    &__tag {
      margin-left: 0;
    }

    &__scroll {
      padding: 12px 8px 28px;
    }

    &__page {
      max-width: 100%;
    }

    &__fallback {
      max-width: 100%;
    }
  }

  .tbtn {
    height: 34px;
    padding: 0 10px;
  }

  .vsep {
    display: none;
  }

  .paper {
    padding: 20px 16px;
  }
}
</style>
