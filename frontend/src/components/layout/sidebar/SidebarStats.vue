<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'

const reports = [
  { icon: 'stats', label: '总览', active: true },
  { icon: 'spark', label: '帮助强度' },
  { icon: 'review', label: '知识点掌握' },
  { icon: 'clock', label: '学习时长' },
  { icon: 'card', label: '消耗明细' },
]

const exports = [
  { icon: 'upload', label: '导出 PDF 报告' },
  { icon: 'docs', label: '导出 CSV 数据' },
]
</script>

<template>
  <div class="sn-head">学习统计</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">报表</div>
      <button v-for="r in reports" :key="r.label" class="sn-item" :class="{ 'is-active': r.active }">
        <AppIcon :name="r.icon" :size="15" />
        <span class="sn-item__ell">{{ r.label }}</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">导出</div>
      <button v-for="e in exports" :key="e.label" class="sn-item">
        <AppIcon :name="e.icon" :size="15" />
        <span class="sn-item__ell">{{ e.label }}</span>
      </button>
    </div>
  </div>
</template>
