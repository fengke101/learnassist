<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { ViewerProps } from './types'

const props = defineProps<ViewerProps>()

const images = computed(() => props.content.images ?? [])
const index = ref(0)
const zoom = ref(1)

const current = computed(() => images.value[index.value])

/** 页码锚点对应到第几张图（1 基） */
watch(
  () => props.anchor?.page,
  (p) => {
    if (p && p >= 1 && p <= images.value.length) index.value = p - 1
  },
  { immediate: true },
)

function prev() {
  if (index.value > 0) index.value--
}

function next() {
  if (index.value < images.value.length - 1) index.value++
}
</script>

<template>
  <div class="imgv">
    <div class="imgv__bar">
      <button class="nbtn" :disabled="index <= 0" @click="prev">‹</button>
      <span class="imgv__pager">{{ index + 1 }} / {{ images.length }}</span>
      <button class="nbtn" :disabled="index >= images.length - 1" @click="next">›</button>

      <div class="vsep" />
      <button class="nbtn nbtn--wide" @click="zoom = Math.max(0.5, +(zoom - 0.2).toFixed(1))">−</button>
      <span class="imgv__zoom">{{ Math.round(zoom * 100) }}%</span>
      <button class="nbtn nbtn--wide" @click="zoom = Math.min(3, +(zoom + 0.2).toFixed(1))">+</button>
      <button class="nbtn nbtn--wide" @click="zoom = 1">重置</button>
    </div>

    <div class="imgv__stage">
      <img v-if="current" :src="current" class="imgv__img" :style="{ transform: `scale(${zoom})` }" alt="板书" />
      <div v-else class="imgv__empty">这份文档没有可显示的图片</div>
    </div>

    <div v-if="images.length > 1" class="imgv__thumbs">
      <button
        v-for="(src, i) in images"
        :key="i"
        class="thumb"
        :class="{ 'is-active': i === index }"
        @click="index = i"
      >
        <img :src="src" alt="" />
        <span class="thumb__no">{{ i + 1 }}</span>
      </button>
    </div>
  </div>
</template>

<style scoped lang="scss">
.imgv {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;

  &__bar {
    flex: 0 0 44px;
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
    border-bottom: 1px solid var(--line);
    background: var(--card);
  }

  &__pager,
  &__zoom {
    font-size: 11.5px;
    color: var(--muted);
    min-width: 54px;
    text-align: center;
    font-variant-numeric: tabular-nums;
  }

  &__stage {
    flex: 1;
    overflow: auto;
    background: #f0ece5;
    display: grid;
    place-items: center;
    padding: 26px;
    min-height: 0;
  }

  &__img {
    max-width: 100%;
    max-height: 100%;
    border: 1px solid #e6e0d6;
    border-radius: 2px;
    box-shadow: 0 2px 10px rgba(44, 40, 37, 0.12);
    transition: transform 0.18s;
    background: #fff;
  }

  &__empty {
    font-size: 12.5px;
    color: #948c82;
  }

  &__thumbs {
    flex: 0 0 auto;
    display: flex;
    gap: 8px;
    padding: 10px 16px;
    overflow-x: auto;
    border-top: 1px solid var(--line);
    background: var(--card);
  }
}

.nbtn {
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 1px solid var(--line-2);
  border-radius: 6px;
  background: var(--card);
  color: var(--text-2);
  font-size: 15px;
  cursor: pointer;

  &--wide {
    width: auto;
    padding: 0 9px;
    font-size: 11.5px;
  }

  &:hover:not(:disabled) {
    background: var(--hover-bg);
  }

  &:disabled {
    opacity: 0.4;
    cursor: not-allowed;
  }
}

.vsep {
  width: 1px;
  height: 16px;
  background: var(--line-2);
  margin: 0 2px;
}

.thumb {
  position: relative;
  flex: 0 0 auto;
  width: 72px;
  height: 50px;
  padding: 0;
  border: 1px solid var(--line-2);
  border-radius: 5px;
  overflow: hidden;
  background: #fff;
  cursor: pointer;
  transition: 0.14s;

  img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }

  &__no {
    position: absolute;
    left: 3px;
    bottom: 2px;
    font-size: 9px;
    color: #fff;
    background: rgba(0, 0, 0, 0.45);
    padding: 0 4px;
    border-radius: 3px;
  }

  &.is-active {
    border-color: var(--primary);
    box-shadow: 0 0 0 2px var(--primary-soft);
  }
}
</style>
