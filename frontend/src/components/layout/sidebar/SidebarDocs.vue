<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { documentApi } from '@/api/modules/document'
import { useAsync } from '@/composables/useAsync'
import { useDocFilters } from '@/composables/useDocFilters'
import type { Course } from '@/types/models'

const { data: courses, loading: loadingCourses } = useAsync<Course[]>(
  () => documentApi.courses(),
  [],
)

const { query, setQuery, clearAll, isActive } = useDocFilters()

const totalDocs = computed(() => courses.value.reduce((n, c) => n + c.docCount, 0))

/** 只看某状态时的高亮判断 */
function statusActive(status: 'PARSING' | 'FAILED') {
  return query.value.status === status
}

function pickCourse(id: number) {
  // 再点一次同一课程则取消筛选
  if (query.value.courseId === id) setQuery({ course: undefined })
  else setQuery({ course: String(id) })
}

function pickStatus(status: 'PARSING' | 'FAILED') {
  if (query.value.status === status) setQuery({ status: undefined })
  else setQuery({ status })
}
</script>

<template>
  <div class="sn-head">
    <span>文档库</span>
  </div>

  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">全部资料{{ totalDocs ? ` · ${totalDocs}` : '' }}</div>

      <button
        class="sn-item"
        :class="{ 'is-active': isActive({}) && !query.keyword }"
        @click="clearAll()"
      >
        <AppIcon name="folder" :size="15" />
        <span class="sn-item__ell">全部文档</span>
      </button>

      <button
        class="sn-item"
        :class="{ 'is-active': query.sort === 'updated' && !query.type && !query.status }"
        @click="setQuery({ sort: 'updated' })"
      >
        <AppIcon name="clock" :size="15" />
        <span class="sn-item__ell">最近上传</span>
      </button>

      <button class="sn-item is-disabled" disabled title="收藏功能待后端支持">
        <AppIcon name="spark" :size="15" />
        <span class="sn-item__ell">已收藏</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">按课程</div>

      <template v-if="loadingCourses">
        <div v-for="i in 4" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>

      <template v-else-if="!courses.length">
        <div class="sn-note">还没有课程。上传资料时会自动归入。</div>
      </template>

      <template v-else>
        <button
          v-for="c in courses"
          :key="c.id"
          class="sn-item"
          :class="{ 'is-active': query.courseId === c.id }"
          @click="pickCourse(c.id)"
        >
          <AppIcon name="review" :size="15" />
          <span class="sn-item__ell">{{ c.name }}</span>
          <span class="sn-item__time">{{ c.docCount }}</span>
        </button>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">状态</div>

      <button class="sn-item" :class="{ 'is-active': statusActive('PARSING') }" @click="pickStatus('PARSING')">
        <AppIcon name="refresh" :size="15" />
        <span class="sn-item__ell">处理队列</span>
      </button>

      <button class="sn-item" :class="{ 'is-active': statusActive('FAILED') }" @click="pickStatus('FAILED')">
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

.sn-item.is-disabled {
  opacity: 0.45;
  cursor: not-allowed;

  &:hover {
    background: none;
  }
}

.sk {
  display: block;
  height: 10px;
  width: 62%;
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
