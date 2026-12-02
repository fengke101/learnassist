<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import SidebarHome from './sidebar/SidebarHome.vue'
import SidebarDocs from './sidebar/SidebarDocs.vue'
import SidebarChat from './sidebar/SidebarChat.vue'
import SidebarReader from './sidebar/SidebarReader.vue'
import SidebarHelp from './sidebar/SidebarHelp.vue'
import SidebarProfile from './sidebar/SidebarProfile.vue'
import SidebarReview from './sidebar/SidebarReview.vue'
import SidebarStats from './sidebar/SidebarStats.vue'
import SidebarSettings from './sidebar/SidebarSettings.vue'
import SidebarBlank from './sidebar/SidebarBlank.vue'

const route = useRoute()

const panel = computed(() => {
  switch (route.name) {
    case 'home':
      return SidebarHome
    case 'docs':
      return SidebarDocs
    case 'reader':
      return SidebarReader
    case 'chat':
      return SidebarChat
    case 'review':
      return SidebarReview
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
  <aside class="sidebar">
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
</style>
