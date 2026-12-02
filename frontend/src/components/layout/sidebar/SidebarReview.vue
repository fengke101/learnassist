<script setup lang="ts">
import { computed } from 'vue'
import { reviewApi } from '@/api/modules/review'
import { useAsync } from '@/composables/useAsync'
import type { ReviewItem } from '@/types/models'

const { data: queue, loading } = useAsync<ReviewItem[]>(() => reviewApi.queue(), [])

const total = computed(() => queue.value.length)
const progress = 0
</script>

<template>
  <div class="sn-head">复习队列</div>
  <div class="sn-body">
    <div class="today">
      <div class="today__label">今日进度</div>
      <div class="today__value">
        <span class="today__num">0</span>
        <span class="today__total">/ {{ total }} 已完成</span>
      </div>
      <div class="today__bar"><i :style="{ width: progress + '%' }" /></div>
    </div>

    <div class="sn-group">
      <div class="sn-label">接下来</div>

      <template v-if="loading">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>

      <template v-else-if="!total">
        <div class="sn-note">队列是空的。学完一份资料后会自动排出复习计划。</div>
      </template>

      <template v-else>
        <button v-for="(r, i) in queue" :key="r.id" class="sn-item" :class="{ 'is-active': i === 0 }">
          <span class="sn-item__ell">{{ r.name }}</span>
          <span class="sn-item__time">{{ i === 0 ? '当前' : r.subject }}</span>
        </button>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">已完成</div>
      <div class="sn-note">本轮还没有完成任何知识点。</div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.today {
  margin: 8px 8px 14px;
  padding: 11px;
  background: var(--primary-soft);
  border: 1px solid var(--primary-soft2);
  border-radius: 7px;

  &__label {
    font-size: 11px;
    font-weight: 600;
    color: var(--primary);
    margin-bottom: 6px;
  }

  &__value {
    display: flex;
    align-items: baseline;
    gap: 5px;
  }

  &__num {
    font-size: 20px;
    font-weight: 700;
    letter-spacing: -0.5px;
    color: var(--primary);
    line-height: 1.1;
  }

  &__total {
    font-size: 11px;
    color: var(--muted);
  }

  &__bar {
    height: 4px;
    margin-top: 9px;
    border-radius: 3px;
    background: var(--primary-soft2);
    overflow: hidden;

    i {
      display: block;
      height: 100%;
      border-radius: 3px;
      background: var(--primary);
    }
  }
}

.sn-item--skeleton {
  pointer-events: none;
}

.sk {
  display: block;
  height: 10px;
  width: 66%;
  border-radius: 4px;
  background: linear-gradient(90deg, var(--sunken) 25%, var(--head-bg) 45%, var(--sunken) 65%);
  background-size: 220% 100%;
  animation: shimmer 1.5s ease-in-out infinite;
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
