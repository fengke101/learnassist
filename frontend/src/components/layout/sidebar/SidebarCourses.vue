<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { courseApi } from '@/api/modules/course'
import { useAsync } from '@/composables/useAsync'
import type { Course } from '@/types/models'

const route = useRoute()
const { data: courses, loading, reload } = useAsync<Course[]>(() => courseApi.list(), [])

const activeId = computed(() => {
  const n = Number(route.query.id)
  return Number.isFinite(n) && n > 0 ? n : null
})
</script>

<template>
  <div class="sn-head">课程</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">课程 = 资料组 + 对话组 + 题库</div>
      <template v-if="loading">
        <div v-for="i in 3" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>
      <template v-else-if="!courses.length">
        <div class="sn-note">还没有课程。在右侧新建一门，再把资料和对话加进来。</div>
      </template>
      <template v-else>
        <RouterLink
          v-for="c in courses"
          :key="c.id"
          :to="'/courses?id=' + c.id"
          class="sn-item"
          :class="{ 'is-active': c.id === activeId }"
        >
          <span class="sn-item__ell">{{ c.name }}</span>
          <span class="sn-item__time">题库 {{ c.itemCount ?? 0 }}</span>
        </RouterLink>
      </template>
    </div>

    <div class="sn-group">
      <div class="sn-label">按课程复习</div>
      <RouterLink to="/review" class="sn-item">
        <span class="sn-item__ell">打开复习页</span>
        <span class="sn-item__time">→</span>
      </RouterLink>
      <div class="sn-note">
        在复习页顶部选择课程，就能只看这门课的知识点，并继续让 AI 出题。
      </div>
    </div>

    <div style="padding: 4px 8px 10px">
      <button class="btn btn--sm" type="button" @click="reload()">刷新课程</button>
    </div>
  </div>
</template>
