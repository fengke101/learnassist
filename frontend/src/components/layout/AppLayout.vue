<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useLayoutStore } from '@/stores/layout'
import AppTopbar from './AppTopbar.vue'
import AppRail from './AppRail.vue'
import AppSidebar from './AppSidebar.vue'
import AiPanel from './AiPanel.vue'
import AppTaskbar from './AppTaskbar.vue'

const layout = useLayoutStore()
const route = useRoute()

/** 阅读器、对话这类需要占满高度的页面不要外层内边距 */
const isBleed = computed(() => route.meta.bleed === true)

/**
 * 移动端（<768px）抽屉开关。桌面上这两个状态不起作用：
 * 侧栏 / AI 面板的显隐仍由 layout store 的 collapsed 控制，抽屉类名只在移动断点生效。
 */
const sidebarDrawer = ref(false)
const aiDrawer = ref(false)
const drawerOpen = computed(() => sidebarDrawer.value || aiDrawer.value)

function openSidebar() {
  if (!layout.sidebarVisible) return
  aiDrawer.value = false
  sidebarDrawer.value = true
}

function openAi() {
  if (!layout.aiAvailable) return
  sidebarDrawer.value = false
  aiDrawer.value = true
}

function closeDrawers() {
  sidebarDrawer.value = false
  aiDrawer.value = false
}

/* 移动端点了侧栏里的条目后跳转，抽屉要跟着收起 */
watch(() => route.fullPath, closeDrawers)
</script>

<template>
  <div class="layout">
    <AppTopbar class="layout__top" @open-ai="openAi" />

    <div class="layout__body">
      <AppRail @open-sidebar="openSidebar" />

      <AppSidebar
        v-if="layout.sidebarVisible && (!layout.sidebarCollapsed || sidebarDrawer)"
        :open="sidebarDrawer"
        @close="closeDrawers"
      />

      <main class="layout__main" :class="{ 'is-bleed': isBleed }">
        <router-view />
      </main>

      <AiPanel
        v-if="layout.aiAvailable && (!layout.aiCollapsed || aiDrawer)"
        :drawer="aiDrawer"
        @close="closeDrawers"
      />
    </div>

    <AppTaskbar class="layout__foot" />

    <div v-if="drawerOpen" class="layout__scrim" @click="closeDrawers" />
  </div>
</template>

<style scoped lang="scss">
.layout {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg);

  &__top {
    flex: 0 0 48px;
  }

  &__body {
    flex: 1;
    display: grid;
    grid-template-columns: 62px auto minmax(0, 1fr) auto;
    min-height: 0;
  }

  &__main {
    min-width: 0;
    overflow-y: auto;
    overflow-x: hidden;
    padding: 20px 24px 28px;

    &.is-bleed {
      padding: 0;
      overflow: hidden;
      display: flex;
      flex-direction: column;
    }
  }

  &__foot {
    flex: 0 0 36px;
  }

  /* 抽屉遮罩：只在移动断点出现 */
  &__scrim {
    display: none;
    position: fixed;
    inset: 0;
    background: rgba(20, 18, 16, 0.42);
    z-index: 140;
  }
}

/* 768px 以下：rail 转底部 tab bar，页面塌成单列，侧栏 / AI 面板转抽屉 */
@media (max-width: 767.98px) {
  .layout {
    /* 移动浏览器的地址栏会伸缩，dvh 才是真实可视高度 */
    height: 100vh;
    height: 100dvh;
    /* 底部 tab bar 是 fixed 的，用内边距把内容区顶上去，taskbar 顺势落在 tab bar 上方 */
    padding-bottom: calc(var(--nav-h, 56px) + var(--safe-b, 0px));

    &__body {
      display: flex;
      flex-direction: column;
    }

    &__main {
      flex: 1 1 auto;
      min-height: 0;
      padding: 12px 12px 16px;
    }

    &__foot {
      flex: 0 0 var(--taskbar-h, 44px);
    }

    &__scrim {
      display: block;
    }
  }
}
</style>
