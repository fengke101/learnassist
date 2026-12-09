<script setup lang="ts">
import { useRoute } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'

interface RailItem {
  label: string
  icon: string
  to: string
  match: string
}

const items: RailItem[] = [
  { label: '工作台', icon: 'home', to: '/', match: 'home' },
  { label: '文档', icon: 'docs', to: '/docs', match: 'docs' },
  { label: '对话', icon: 'chat', to: '/chat', match: 'chat' },
  { label: '复习', icon: 'review', to: '/review', match: 'review' },
  { label: '统计', icon: 'stats', to: '/stats', match: 'stats' },
  { label: '工坊', icon: 'palette', to: '/workshop', match: 'workshop' },
  { label: '设置', icon: 'settings', to: '/settings', match: 'settings' },
]

const route = useRoute()
const isActive = (m: string) => route.name === m
</script>

<template>
  <nav class="rail">
    <RouterLink
      v-for="it in items"
      :key="it.match"
      :to="it.to"
      class="rail__item"
      :class="{ 'is-active': isActive(it.match) }"
    >
      <AppIcon :name="it.icon" :size="19" />
      <span>{{ it.label }}</span>
    </RouterLink>

    <div class="rail__spacer" />

    <RouterLink to="/help" class="rail__item" :class="{ 'is-active': isActive('help') }">
      <AppIcon name="help" :size="19" />
      <span>帮助</span>
    </RouterLink>
  </nav>
</template>

<style scoped lang="scss">
.rail {
  background: var(--card);
  border-right: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 8px 0 6px;
  gap: 2px;

  &__item {
    width: 50px;
    padding: 7px 0 5px;
    border-radius: var(--r);
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 3px;
    color: var(--muted);
    font-size: 10px;
    position: relative;
    text-decoration: none;
    transition: background 0.14s, color 0.14s;

    &:hover {
      background: var(--hover-bg);
      color: var(--text-2);
    }

    &.is-active {
      background: var(--primary-soft);
      color: var(--primary);
      font-weight: 600;

      &::before {
        content: '';
        position: absolute;
        left: -6px;
        top: 50%;
        transform: translateY(-50%);
        width: 3px;
        height: 20px;
        border-radius: 0 2px 2px 0;
        background: var(--primary);
      }
    }
  }

  &__spacer {
    flex: 1;
  }
}
</style>
