<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'

const courses = [
  { name: '操作系统', count: 7 },
  { name: '数据结构', count: 5 },
  { name: '线性代数', count: 3 },
  { name: '计算机网络', count: 4 },
  { name: '概率论', count: 3 },
  { name: '高等数学', count: 2 },
]
</script>

<template>
  <div class="sn-head">
    <span>文档库</span>
    <button class="sn-head__btn" title="新建文件夹"><AppIcon name="plus" :size="13" /></button>
  </div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">全部资料 · 24</div>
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
      <button v-for="c in courses" :key="c.name" class="sn-item">
        <AppIcon name="review" :size="15" />
        <span class="sn-item__ell">{{ c.name }}</span>
        <span class="sn-item__time">{{ c.count }}</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">状态</div>
      <button class="sn-item">
        <AppIcon name="refresh" :size="15" />
        <span class="sn-item__ell">处理队列</span>
        <span class="sn-item__time">3</span>
      </button>
      <button class="sn-item">
        <AppIcon name="alert" :size="15" />
        <span class="sn-item__ell">需要重试</span>
        <span class="sn-item__time">1</span>
      </button>
    </div>
  </div>
</template>
