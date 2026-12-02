<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'

const entries = [
  { icon: 'plus', label: '新建文档' },
  { icon: 'review', label: '开始复习' },
  { icon: 'check', label: '今日待办' },
  { icon: 'stats', label: '学习报告' },
]

const recent = [
  { icon: 'docs', label: '第3章 操作系统-进程调度', time: '14:32' },
  { icon: 'microphone', label: '数据结构-红黑树课堂录音', time: '13:08' },
  { icon: 'monitor', label: '线性代数-矩阵分解', time: '昨天' },
  { icon: 'docs', label: '概率论-大数定律', time: '昨天' },
  { icon: 'docs', label: '计算机网络-TCP三次握手', time: '5月20' },
  { icon: 'docs', label: '英语-学术写作句型', time: '5月19' },
]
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
      <button v-for="r in recent" :key="r.label" class="sn-item">
        <AppIcon :name="r.icon" :size="15" />
        <span class="sn-item__ell">{{ r.label }}</span>
        <span class="sn-item__time">{{ r.time }}</span>
      </button>
    </div>
  </div>
</template>
