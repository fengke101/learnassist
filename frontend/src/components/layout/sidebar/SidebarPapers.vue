<script setup lang="ts">
import { examPaperApi } from '@/api/modules/examPaper'
import { useAsync } from '@/composables/useAsync'
import type { ExamPaperSummary } from '@/types/models'

const { data: papers, loading, reload } = useAsync<ExamPaperSummary[]>(() => examPaperApi.list(), [])
</script>

<template>
  <div class="sn-head">出卷</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">出卷说明</div>
      <div class="sn-note">
        选课程 → 可上传/粘贴参考试卷 → 设置各题型数量 → 生成。试卷与参考答案分开保存，可查看/下载；
        题目内容来自课程资料，参考试卷只影响风格、难度与表述。
      </div>
      <RouterLink to="/courses" class="sn-item">
        <span class="sn-item__ell">课程管理</span>
        <span class="sn-item__time">→</span>
      </RouterLink>
      <RouterLink to="/review" class="sn-item">
        <span class="sn-item__ell">按课程复习</span>
        <span class="sn-item__time">→</span>
      </RouterLink>
    </div>

    <div class="sn-group">
      <div class="sn-label">最近的试卷</div>
      <template v-if="loading">
        <div v-for="i in 3" :key="i" class="sn-item sn-item--skeleton"><span class="sk" /></div>
      </template>
      <template v-else-if="!papers.length">
        <div class="sn-note">还没有试卷。</div>
      </template>
      <template v-else>
        <RouterLink v-for="p in papers.slice(0, 6)" :key="p.id" :to="'/papers?paper=' + p.id" class="sn-item">
          <span class="sn-item__ell">{{ p.title }}</span>
          <span class="sn-item__time">{{ p.questionCount ?? 0 }} 题</span>
        </RouterLink>
      </template>
      <div style="padding: 4px 8px 10px">
        <button class="btn btn--sm" type="button" @click="reload()">刷新试卷</button>
      </div>
    </div>
  </div>
</template>
