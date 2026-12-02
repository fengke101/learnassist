<script setup lang="ts">
import { computed } from 'vue'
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
</script>

<template>
  <div class="layout">
    <AppTopbar class="layout__top" />

    <div class="layout__body">
      <AppRail />

      <AppSidebar v-if="layout.sidebarVisible && !layout.sidebarCollapsed" />

      <main class="layout__main" :class="{ 'is-bleed': isBleed }">
        <router-view />
      </main>

      <AiPanel v-if="layout.aiAvailable && !layout.aiCollapsed" />
    </div>

    <AppTaskbar class="layout__foot" />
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
}
</style>
