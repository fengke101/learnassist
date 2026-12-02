<script setup lang="ts">
import { useLayoutStore } from '@/stores/layout'
import AppTopbar from './AppTopbar.vue'
import AppRail from './AppRail.vue'
import AppSidebar from './AppSidebar.vue'
import AiPanel from './AiPanel.vue'
import AppTaskbar from './AppTaskbar.vue'

const layout = useLayoutStore()
</script>

<template>
  <div class="layout">
    <AppTopbar class="layout__top" />

    <div class="layout__body">
      <AppRail />

      <AppSidebar v-if="layout.sidebarVisible && !layout.sidebarCollapsed" />

      <main class="layout__main">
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
  }

  &__foot {
    flex: 0 0 36px;
  }
}
</style>
