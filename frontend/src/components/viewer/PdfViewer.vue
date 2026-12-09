<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { page: number }): void }>()

const scale = ref(1)
const pageEls = ref<Record<number, HTMLElement | null>>({})
const flashPage = ref<number | null>(null)
const scrollEl = ref<HTMLElement | null>(null)

/**
 * 当前页用「数组下标」表示，不是页码。
 *
 * <p>PDF 的 pageNo 是原文里的真实页码——从 PDF 第 37 页切出来的文档，
 * 它的三页就是 37 / 38 / 39。拿页码当索去翻页，第 2 页永远找不到元素，
 * 按钮点了没反应，这就是之前「下一页点不动」的原因。
 */
const idx = ref(0)
const total = computed(() => props.content.pages.length)
const currentNo = computed(() => props.content.pages[idx.value]?.pageNo ?? 1)

function setPageEl(no: number, el: Element | null) {
  pageEls.value[no] = el as HTMLElement | null
}

function scrollToPage(no: number, smooth = true) {
  const el = pageEls.value[no]
  if (!el) return
  el.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'start' })
  flashPage.value = no
  window.setTimeout(() => {
    if (flashPage.value === no) flashPage.value = null
  }, 1600)
}

watch(
  () => props.anchor?.page,
  async (p) => {
    if (!p) return
    await nextTick()
    const i = props.content.pages.findIndex((x) => x.pageNo === p)
    if (i >= 0) {
      idx.value = i
      scrollToPage(p)
    }
  },
  { immediate: true },
)

function go(delta: number) {
  const next = Math.min(Math.max(0, idx.value + delta), total.value - 1)
  if (next === idx.value) return
  idx.value = next
  scrollToPage(currentNo.value)
  emit('locate', { page: currentNo.value })
}

/** 手动滚动时让页码跟着走，否则工具栏的「x / y」会一直停在原处 */
let scrollRaf = 0
function onScroll() {
  if (scrollRaf) return
  scrollRaf = requestAnimationFrame(() => {
    scrollRaf = 0
    const box = scrollEl.value
    if (!box) return
    const top = box.getBoundingClientRect().top
    let best = 0
    let bestDist = Number.POSITIVE_INFINITY
    props.content.pages.forEach((p, i) => {
      const el = pageEls.value[p.pageNo]
      if (!el) return
      const d = Math.abs(el.getBoundingClientRect().top - top)
      if (d < bestDist) {
        bestDist = d
        best = i
      }
    })
    idx.value = best
  })
}
</script>

<template>
  <div class="pdfv">
    <div class="pdfv__bar">
      <button class="tbtn" :disabled="idx <= 0" @click="go(-1)">‹ 上一页</button>
      <span class="pdfv__pager">{{ idx + 1 }} / {{ total }}</span>
      <button class="tbtn" :disabled="idx >= total - 1" @click="go(1)">下一页 ›</button>

      <div class="vsep" />
      <button class="tbtn" @click="scale = Math.max(0.85, +(scale - 0.1).toFixed(2))">−</button>
      <span class="pdfv__scale">{{ Math.round(scale * 100) }}%</span>
      <button class="tbtn" @click="scale = Math.min(1.6, +(scale + 0.1).toFixed(2))">+</button>
    </div>

    <div ref="scrollEl" class="pdfv__scroll" @scroll.passive="onScroll">
      <div class="pdfv__inner" :style="{ zoom: scale }">
        <section
          v-for="p in content.pages"
          :key="p.pageNo"
          :ref="(el) => setPageEl(p.pageNo, el as Element | null)"
          class="paper"
          :class="{ 'is-flash': flashPage === p.pageNo }"
        >
          <div class="paper__head">
            <span class="paper__no">第 {{ p.pageNo }} 页</span>
            <span class="paper__title">{{ p.title }}</span>
          </div>

          <ContentBlocks :blocks="p.blocks" />

          <div class="paper__foot">{{ p.pageNo }}</div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.pdfv {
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

  &__scroll {
    flex: 1;
    overflow-y: auto;
    background: #f0ece5;
    padding: 22px 20px 40px;
    min-height: 0;
  }

  &__inner {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
    transform-origin: top center;
  }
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

/* 纸张：固定白底，不跟随主题 */
.paper {
  position: relative;
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 2px;
  box-shadow: 0 1px 4px rgba(44, 40, 37, 0.08);
  padding: 38px 44px 34px;
  margin-bottom: 20px;
  transition: box-shadow 0.3s, border-color 0.3s;

  &.is-flash {
    border-color: #e0a83a;
    box-shadow: 0 0 0 3px rgba(224, 168, 58, 0.28), 0 2px 8px rgba(44, 40, 37, 0.12);
  }

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 20px;
  }

  &__no {
    font-size: 10px;
    color: #b3aba0;
    letter-spacing: 0.6px;
  }

  &__title {
    font-size: 10px;
    color: #b3aba0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__foot {
    margin-top: 30px;
    padding-top: 10px;
    border-top: 1px solid #ece7de;
    text-align: center;
    font-size: 10.5px;
    color: #b3aba0;
  }
}
</style>
