import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

/**
 * 五区布局的可见性与宽度控制。
 * 尺寸是设计系统里定死的：图标栏 62 / 侧栏 260 / AI 面板 380 / 顶栏 48 / 任务条 36。
 */
export const useLayoutStore = defineStore('layout', () => {
  const sidebarCollapsed = ref(false)

  /**
   * AI 面板是否折叠。
   *
   * <p>1100px 以下默认折叠：768–1099 这个区间如果展开，sidebar 200 + AI 300
   * 会把 main 挤到 200 多像素，比手机还难读。折叠后 main 拿到全宽，
   * 想用 AI 的话顶栏按钮还能展开。
   *
   * <p>移动端（<768）走另一套：AI 面板变 fixed 抽屉，由 AppLayout 的 aiDrawer
   * 控制，和这个状态无关。
   */
  const aiCollapsed = ref(
    typeof window !== 'undefined' && window.matchMedia('(max-width: 1099px)').matches,
  )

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
