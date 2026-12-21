<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import SidebarHome from './sidebar/SidebarHome.vue'
import SidebarDocs from './sidebar/SidebarDocs.vue'
import SidebarCourses from './sidebar/SidebarCourses.vue'
import SidebarChat from './sidebar/SidebarChat.vue'
import SidebarReader from './sidebar/SidebarReader.vue'
import SidebarHelp from './sidebar/SidebarHelp.vue'
import SidebarProfile from './sidebar/SidebarProfile.vue'
import SidebarReview from './sidebar/SidebarReview.vue'
import SidebarPapers from './sidebar/SidebarPapers.vue'
import SidebarStats from './sidebar/SidebarStats.vue'
import SidebarSettings from './sidebar/SidebarSettings.vue'
import SidebarBlank from './sidebar/SidebarBlank.vue'

/** 移动端抽屉是否展开（桌面忽略） */
withDefaults(defineProps<{ open?: boolean }>(), { open: false })

defineEmits<{ (e: 'close'): void }>()

const route = useRoute()

const panel = computed(() => {
  switch (route.name) {
    case 'home':
      return SidebarHome
    case 'docs':
      return SidebarDocs
    case 'courses':
      return SidebarCourses
    case 'reader':
      return SidebarReader
    case 'chat':
      return SidebarChat
    case 'review':
      return SidebarReview
    case 'papers':
      return SidebarPapers
    case 'stats':
      return SidebarStats
    case 'settings':
      return SidebarSettings
    case 'help':
      return SidebarHelp
    case 'profile':
      return SidebarProfile
    default:
      return SidebarBlank
  }
})
</script>

<template>
  <aside class="sidebar" :class="{ 'is-open': open }">
    <component :is="panel" />
  </aside>
</template>

<style scoped lang="scss">
.sidebar {
  width: 260px;
  background: var(--card);
  border-right: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

/* 768px ~ 1099px：侧栏收窄到 200 */
@media (min-width: 768px) and (max-width: 1099.98px) {
  .sidebar {
    width: 200px;
  }
}

/* 768px 以下：侧栏变成左侧抽屉，由 rail 上的汉堡按钮唤起 */
@media (max-width: 767.98px) {
  .sidebar {
    position: fixed;
    top: 0;
    bottom: 0;
    left: 0;
    z-index: 150;
    width: 280px;
    max-width: 84vw;
    box-shadow: var(--sh-2);
    transform: translateX(-100%);
    transition: transform 0.24s ease;

    &.is-open {
      transform: none;
    }
  }
}

/* 关闭动画对减少动态偏好的用户直接省掉 */
@media (prefers-reduced-motion: reduce) {
  .sidebar {
    transition: none;
  }
}
</style>
