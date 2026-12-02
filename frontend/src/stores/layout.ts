import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

/**
 * 五区布局的可见性与宽度控制。
 * 尺寸是设计系统里定死的：图标栏 62 / 侧栏 260 / AI 面板 380 / 顶栏 48 / 任务条 36。
 */
export const useLayoutStore = defineStore('layout', () => {
  const sidebarCollapsed = ref(false)
  const aiCollapsed = ref(false)
  const aiAvailable = ref(true)

  /** 路由决定当前页是否有侧栏，页面挂载时设置 */
  const sidebarVisible = ref(true)

  const sidebarWidth = computed(() => (sidebarCollapsed.value || !sidebarVisible.value ? 0 : 260))
  const aiWidth = computed(() => (aiCollapsed.value || !aiAvailable.value ? 0 : 380))

  function toggleSidebar() {
    sidebarCollapsed.value = !sidebarCollapsed.value
  }

  function toggleAi() {
    aiCollapsed.value = !aiCollapsed.value
  }

  function setSidebarVisible(v: boolean) {
    sidebarVisible.value = v
  }

  function setAiAvailable(v: boolean) {
    aiAvailable.value = v
  }

  return {
    sidebarCollapsed,
    aiCollapsed,
    aiAvailable,
    sidebarVisible,
    sidebarWidth,
    aiWidth,
    toggleSidebar,
    toggleAi,
    setSidebarVisible,
    setAiAvailable,
  }
})
