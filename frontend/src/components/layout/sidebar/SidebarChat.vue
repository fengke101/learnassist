<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'

const groups = [
  {
    label: '今天',
    items: ['进程调度和线程调度的区别', '红黑树删除的三种情况', '矩阵特征值怎么求'],
  },
  {
    label: '昨天',
    items: ['TCP 三次握手为什么不能是两次', '大数定律与中心极限定理'],
  },
  {
    label: '更早',
    items: ['期末复习重点梳理', '级数收敛判别法总结', '进程同步与信号量'],
  },
]
</script>

<template>
  <div class="sn-head">对话</div>
  <button class="sn-new">
    <AppIcon name="plus" :size="14" :stroke-width="2.2" />
    新对话
  </button>
  <div class="sn-body">
    <div v-for="g in groups" :key="g.label" class="sn-group">
      <div class="sn-label">{{ g.label }}</div>
      <button v-for="(t, i) in g.items" :key="t" class="sn-item" :class="{ 'is-active': g.label === '今天' && i === 0 }">
        <span class="sn-item__ell">{{ t }}</span>
      </button>
    </div>
  </div>
</template>
