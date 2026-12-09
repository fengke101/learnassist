<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'
import { statsApi } from '@/api/modules/stats'
import { scrollToSection } from '@/utils/scroll'
import { errorText, toast } from '@/utils/feedback'

interface Report {
  icon: string
  label: string
  section?: string
}

const reports: Report[] = [
  { icon: 'stats', label: '总览', section: 'stat-metrics' },
  { icon: 'spark', label: '帮助强度', section: 'stat-chart' },
  { icon: 'review', label: '知识点掌握', section: 'stat-mastery' },
  { icon: 'card', label: '消耗明细', section: 'stat-cost' },
  { icon: 'clock', label: '学习时长' },
]

const exports: { icon: string; label: string; kind: 'pdf' | 'csv' }[] = [
  { icon: 'upload', label: '导出 PDF 报告', kind: 'pdf' },
  { icon: 'docs', label: '导出 CSV 数据', kind: 'csv' },
]

const active = ref('stat-metrics')

async function onReport(r: Report) {
  if (r.section) {
    active.value = r.section
    scrollToSection(r.section)
    return
  }
  // 学习时长没有独立区块，直接取数据用提示呈现
  try {
    const d = await statsApi.duration('30d')
    const hours = (d.totalMinutes / 60).toFixed(1)
    toast.success('近 30 天累计学习 ' + hours + ' 小时，日均 ' + d.averageMinutesPerDay + ' 分钟')
  } catch (e) {
    toast.error(errorText(e))
  }
}

const exporting = ref(false)

async function onExport(kind: 'pdf' | 'csv') {
  if (kind === 'pdf') {
    // 用浏览器打印成 PDF：零依赖，且能保留图表与排版的真实效果
    toast.info('在打印对话框里选「另存为 PDF」')
    await new Promise((r) => setTimeout(r, 300))
    window.print()
    return
  }
  if (exporting.value) return
  exporting.value = true
  try {
    await statsApi.exportCsv('30d')
    toast.success('CSV 已下载')
  } catch (e) {
    toast.error(errorText(e))
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="sn-head">学习统计</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">报表</div>
      <button
        v-for="r in reports"
        :key="r.label"
        class="sn-item"
        :class="{ 'is-active': r.section === active }"
        @click="onReport(r)"
      >
        <AppIcon :name="r.icon" :size="15" />
        <span class="sn-item__ell">{{ r.label }}</span>
        <span v-if="!r.section" class="sn-item__time">待支持</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">导出</div>
      <button v-for="e in exports" :key="e.label" class="sn-item" @click="onExport(e.kind)">
        <AppIcon :name="e.icon" :size="15" />
        <span class="sn-item__ell">{{ e.label }}</span>
      </button>
    </div>
  </div>
</template>