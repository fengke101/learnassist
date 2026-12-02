<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { useAsync } from '@/composables/useAsync'
import { docIcon } from '@/utils/doc'
import type { DocumentItem } from '@/types/models'

const entries = [
  { icon: 'plus', label: '新建文档' },
  { icon: 'review', label: '开始复习' },
  { icon: 'check', label: '今日待办' },
  { icon: 'stats', label: '学习报告' },
]

const { data: recent, loading } = useAsync<DocumentItem[]>(() => documentApi.recent(6), [])
</script>

<template>
  <div class="sn-head">工作台</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">常用入口</div>
      <button v-for="e in entries" :key="e.label" class="sn-item">
        <AppIcon :name="e.icon" :size="15" />
        <span class="sn-item__ell">{{ e.label }}</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">最近打开</div>

      <template v-if="loading">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton">
          <span class="sk" />
        </div>
      </template>

      <template v-else-if="!recent.length">
        <div class="sn-note">还没有打开过任何文档。</div>
      </template>

      <template v-else>
        <button v-for="d in recent" :key="d.id" class="sn-item">
          <AppIcon :name="docIcon(d.type)" :size="15" />
          <span class="sn-item__ell">{{ d.title }}</span>
          <span class="sn-item__time">{{ d.updatedAt.replace('今天 ', '') }}</span>
        </button>
      </template>
    </div>
  </div>
</template>

<style scoped lang="scss">
.sn-item--skeleton {
  pointer-events: none;
}

.sk {
  display: block;
  height: 10px;
  width: 70%;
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
