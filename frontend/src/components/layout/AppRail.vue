<script setup lang="ts">
import { useRoute } from 'vue-router'
import AppIcon from '@/components/base/AppIcon.vue'
import { useLayoutStore } from '@/stores/layout'

interface RailItem {
  label: string
  icon: string
  to: string
  match: string
  /** 只在桌面左侧栏显示（移动端底部 8 格不放课程，从复习页/顶栏进入） */
  hideMobile?: boolean
}

const items: RailItem[] = [
  { label: '工作台', icon: 'home', to: '/', match: 'home' },
  { label: '文档', icon: 'docs', to: '/docs', match: 'docs' },
  { label: '课程', icon: 'folder', to: '/courses', match: 'courses', hideMobile: true },
  { label: '对话', icon: 'chat', to: '/chat', match: 'chat' },
  { label: '复习', icon: 'review', to: '/review', match: 'review' },
  { label: '出卷', icon: 'card', to: '/papers', match: 'papers', hideMobile: true },
  { label: '统计', icon: 'stats', to: '/stats', match: 'stats' },
  { label: '工坊', icon: 'palette', to: '/workshop', match: 'workshop' },
  { label: '设置', icon: 'settings', to: '/settings', match: 'settings' },
]

const emit = defineEmits<{ (e: 'open-sidebar'): void }>()

const layout = useLayoutStore()
const route = useRoute()
const isActive = (m: string) => route.name === m
</script>

<template>
  <nav class="rail">
    <!-- 只在 768px 以下出现：唤起侧栏抽屉 -->
    <button
      v-if="layout.sidebarVisible"
      type="button"
      class="rail__item rail__menu"
      title="打开侧栏"
      @click="emit('open-sidebar')"
    >
      <AppIcon name="menu" :size="19" />
      <span>菜单</span>
    </button>

    <RouterLink
      v-for="it in items"
      :key="it.match"
      :to="it.to"
      class="rail__item"
      :class="{ 'is-active': isActive(it.match), 'rail__item--hide-mobile': it.hideMobile }"
    >
      <AppIcon :name="it.icon" :size="19" />
      <span>{{ it.label }}</span>
    </RouterLink>

    <div class="rail__spacer" />

    <RouterLink
      to="/help"
      class="rail__item rail__item--help"
      :class="{ 'is-active': isActive('help') }"
    >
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

  /* 桌面端没有汉堡按钮 */
  &__menu {
    display: none;
    border: none;
    background: none;
    font-family: inherit;
    cursor: pointer;
  }

  &__spacer {
    flex: 1;
  }
}

/* 768px 以下：左侧图标栏转底部横向 tab bar */
@media (max-width: 767.98px) {
  .rail {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: 130;
    height: calc(var(--nav-h, 56px) + var(--safe-b, 0px));
    padding: 0 2px var(--safe-b, 0px);
    flex-direction: row;
    align-items: stretch;
    gap: 0;
    overflow-x: auto;
    overflow-y: hidden;
    border-right: none;
    border-top: 1px solid var(--line);
    -webkit-overflow-scrolling: touch;
    scrollbar-width: none;

    &::-webkit-scrollbar {
      display: none;
    }

    &__item {
      flex: 1 0 auto;
      justify-content: center;
      width: auto;
      min-width: var(--tap, 44px);
      min-height: 50px;
      padding: 6px 4px 4px;
      border-radius: 0;
      gap: 4px;
      font-size: 10.5px;

      &.is-active {
        background: none;
        color: var(--primary);

        /* 侧边竖条改到底部 tab 的上沿 */
        &::before {
          left: 50%;
          top: 0;
          transform: translateX(-50%);
          width: 22px;
          height: 3px;
          border-radius: 0 0 3px 3px;
        }
      }
    }

    &__menu {
      display: flex;
    }

    /* 底部横排只放 8 格，帮助挪到顶栏「更多」浮层，避免 390 宽下把最后一格挤出屏幕 */
    &__item--help,
    &__item--hide-mobile {
      display: none;
    }

    /* 底部横排不需要中间撑开 */
    &__spacer {
      display: none;
    }
  }
}
</style>
