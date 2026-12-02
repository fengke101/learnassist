<script setup lang="ts">
import AppIcon from '@/components/base/AppIcon.vue'

const groups = [
  {
    label: '模型',
    items: [
      { icon: 'card', label: '模型配置', active: true },
      { icon: 'spark', label: '帮助强度' },
      { icon: 'microphone', label: '语音识别' },
    ],
  },
  {
    label: '通用',
    items: [
      { icon: 'palette', label: '外观主题' },
      { icon: 'shield', label: '隐私与数据' },
      { icon: 'upload', label: '导入导出' },
      { icon: 'help', label: '关于' },
    ],
  },
]
</script>

<template>
  <div class="sn-head">设置</div>
  <div class="sn-body">
    <div v-for="g in groups" :key="g.label" class="sn-group">
      <div class="sn-label">{{ g.label }}</div>
      <button v-for="it in g.items" :key="it.label" class="sn-item" :class="{ 'is-active': it.active }">
        <AppIcon :name="it.icon" :size="15" />
        <span class="sn-item__ell">{{ it.label }}</span>
      </button>
    </div>
  </div>
</template>
