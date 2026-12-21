<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import ContentBlocks from './ContentBlocks.vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()
const emit = defineEmits<{ (e: 'locate', payload: { page: number }): void }>()

const current = ref(1)
const total = computed(() => props.content.pages.length)
const page = computed(() => props.content.pages[current.value - 1])

watch(
  () => props.anchor?.page,
  (p) => {
    if (p && p >= 1 && p <= total.value) current.value = p
  },
  { immediate: true },
)

function go(delta: number) {
  const next = current.value + delta
  if (next < 1 || next > total.value) return
  current.value = next
  emit('locate', { page: next })
}

function jump(no: number) {
  current.value = no
  emit('locate', { page: no })
}
</script>

<template>
  <div class="slides">
    <div class="slides__stage">
      <div class="slide">
        <div class="slide__head">
          <span class="slide__no">{{ current }} / {{ total }}</span>
          <span class="slide__title">{{ page?.title }}</span>
        </div>
        <div class="slide__body">
          <ContentBlocks :blocks="page?.blocks ?? []" />
        </div>
      </div>
    </div>

    <div class="slides__bar">
      <button class="nbtn" :disabled="current <= 1" @click="go(-1)">‹</button>

      <div class="slides__dots">
        <button
          v-for="p in content.pages"
          :key="p.pageNo"
          class="dot"
          :class="{ 'is-active': p.pageNo === current }"
          :title="p.title"
          @click="jump(p.pageNo)"
        />
      </div>

      <button class="nbtn" :disabled="current >= total" @click="go(1)">›</button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.slides {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__stage {
    flex: 1;
    overflow-y: auto;
    background: #f0ece5;
    padding: 26px 20px;
    display: flex;
    align-items: flex-start;
    justify-content: center;
    min-height: 0;
  }

  &__bar {
    flex: 0 0 46px;
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 14px;
    border-top: 1px solid var(--line);
    background: var(--card);
  }

  @media (max-width: 767.98px) {
    &__stage {
      padding: 12px 8px;
    }

    &__bar {
      flex: 0 0 56px;
      padding-bottom: env(safe-area-inset-bottom, 0px);
    }
  }

  &__dots {
    display: flex;
    gap: 5px;
  }
}

.slide {
  width: 100%;
  max-width: 720px;
  aspect-ratio: 16 / 10;
  background: #fff;
  border: 1px solid #e6e0d6;
  border-radius: 3px;
  box-shadow: 0 2px 10px rgba(44, 40, 37, 0.1);
  padding: 40px 48px;
  overflow-y: auto;

  &__head {
    display: flex;
    align-items: baseline;
    gap: 10px;
    padding-bottom: 14px;
    margin-bottom: 22px;
    border-bottom: 2px solid #a8352e;
  }

  &__no {
    font-size: 10.5px;
    color: #b3aba0;
    font-variant-numeric: tabular-nums;
  }

  &__title {
    font-size: 11px;
    color: #948c82;
  }

  &__body {
    font-size: var(--fs-body);
  }
}

.nbtn {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line-2);
  border-radius: 6px;
  background: var(--card);
  color: var(--text-2);
  font-size: 16px;
  cursor: pointer;

  &:hover:not(:disabled) {
    background: var(--hover-bg);
  }

  &:disabled {
    opacity: 0.4;
    cursor: not-allowed;
  }
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  border: none;
  background: var(--line-2);
  cursor: pointer;
  padding: 0;
  transition: 0.16s;

  &.is-active {
    background: var(--primary);
    width: 18px;
    border-radius: 4px;
  }
}

@media (max-width: 767.98px) {
  .slide {
    aspect-ratio: auto;
    min-height: 58vh;
    padding: 18px 14px;
  }

  .nbtn {
    width: var(--tap, 44px);
    height: var(--tap, 44px);
  }

  .slides__dots {
    flex-wrap: wrap;
    justify-content: center;
    max-width: 220px;
  }

  .dot {
    width: 10px;
    height: 10px;
  }
}
</style>
