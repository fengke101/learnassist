<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { useAsync } from '@/composables/useAsync'
import type { Course } from '@/types/models'

const { data: courses, loading } = useAsync<Course[]>(() => documentApi.courses(), [])
</script>

<template>
  <div class="sn-head">
    <span>文档库</span>
    <button class="sn-head__btn" title="新建文件夹"><AppIcon name="plus" :size="13" /></button>
  </div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">全部资料</div>
      <button class="sn-item is-active">
        <AppIcon name="folder" :size="15" />
        <span class="sn-item__ell">全部文档</span>
      </button>
      <button class="sn-item">
        <AppIcon name="clock" :size="15" />
        <span class="sn-item__ell">最近上传</span>
      </button>
      <button class="sn-item">
        <AppIcon name="spark" :size="15" />
        <span class="sn-item__ell">已收藏</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">按课程</div>

      <template v-if="loading">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>

      <template v-else>
        <button v-for="c in courses" :key="c.id" class="sn-item">
          <AppIcon name="review" :size="15" />
          <span class="sn-item__ell">{{ c.name }}</span>
          <span class="sn-item__time">{{ c.docCount }}</span>
        </button>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">状态</div>
      <button class="sn-item">
        <AppIcon name="refresh" :size="15" />
        <span class="sn-item__ell">处理队列</span>
      </button>
      <button class="sn-item">
        <AppIcon name="alert" :size="15" />
        <span class="sn-item__ell">需要重试</span>
      </button>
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
  width: 64%;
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
