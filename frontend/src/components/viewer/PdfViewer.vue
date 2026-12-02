<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { page: number }): void }>()

const scale = ref(1)
const activePage = ref(1)
const pageEls = ref<Record<number, HTMLElement | null>>({})
const flashPage = ref<number | null>(null)

function setPageEl(no: number, el: Element | null) {
  pageEls.value[no] = el as HTMLElement | null
}

function scrollToPage(no: number, smooth = true) {
  const el = pageEls.value[no]
  if (!el) return
  el.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'start' })
  activePage.value = no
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
    scrollToPage(p)
  },
  { immediate: true },
)

const total = () => props.content.pages.length

function go(delta: number) {
  const target = Math.min(Math.max(1, activePage.value + delta), total())
  scrollToPage(target)
  emit('locate', { page: target })
}
</script>

<template>
  <div class="pdfv">
    <div class="pdfv__bar">
      <button class="tbtn" :disabled="activePage <= 1" @click="go(-1)">‹ 上一页</button>
      <span class="pdfv__pager">{{ activePage }} / {{ total() }}</span>
      <button class="tbtn" :disabled="activePage >= total()" @click="go(1)">下一页 ›</button>

      <div class="vsep" />
      <button class="tbtn" @click="scale = Math.max(0.85, +(scale - 0.1).toFixed(2))">−</button>
      <span class="pdfv__scale">{{ Math.round(scale * 100) }}%</span>
      <button class="tbtn" @click="scale = Math.min(1.6, +(scale + 0.1).toFixed(2))">+</button>
    </div>

    <div class="pdfv__scroll">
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
