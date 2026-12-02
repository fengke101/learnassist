<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/base/AppIcon.vue'

const sections = [
  { id: 'start', icon: 'send', label: '快速上手' },
  { id: 'concepts', icon: 'spark', label: '核心概念' },
  { id: 'shortcuts', icon: 'monitor', label: '快捷键' },
  { id: 'faq', icon: 'help', label: '常见问题' },
  { id: 'feedback', icon: 'chat', label: '意见反馈' },
]

const activeId = ref('start')

function goTo(id: string) {
  activeId.value = id
  const el = document.getElementById(id)
  el?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <div class="sn-head">帮助</div>
  <div class="sn-body">
    <div class="sn-group">
      <div class="sn-label">目录</div>
      <button
        v-for="s in sections"
        :key="s.id"
        class="sn-item"
        :class="{ 'is-active': activeId === s.id }"
        @click="goTo(s.id)"
      >
        <AppIcon :name="s.icon" :size="15" />
        <span class="sn-item__ell">{{ s.label }}</span>
      </button>
    </div>

    <div class="sn-group">
      <div class="sn-label">其它</div>
      <RouterLink to="/docs" class="sn-item">
        <AppIcon name="docs" :size="15" />
        <span class="sn-item__ell">去文档库</span>
      </RouterLink>
      <RouterLink to="/settings" class="sn-item">
        <AppIcon name="settings" :size="15" />
        <span class="sn-item__ell">去设置</span>
      </RouterLink>
    </div>
  </div>
</template>
