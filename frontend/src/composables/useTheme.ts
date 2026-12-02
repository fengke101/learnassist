import { ref, watch } from 'vue'

export type ThemeName = 'sand' | 'slate' | 'night' | 'bamboo'

export const THEMES: { key: ThemeName; label: string; desc: string; swatch: string[] }[] = [
  { key: 'sand', label: '暖沙', desc: '默认 · 温润耐看', swatch: ['#f7f4ee', '#a8352e', '#c97a10'] },
  { key: 'slate', label: '冷岩', desc: '理性 · 偏专业工具', swatch: ['#f5f6f8', '#3452c4', '#15803d'] },
  { key: 'night', label: '墨夜', desc: '深色 · 夜间护眼', swatch: ['#15171b', '#e0704f', '#3a414b'] },
  { key: 'bamboo', label: '竹青', desc: '清爽 · 青绿点缀', swatch: ['#f3f8f6', '#0f766e', '#b45309'] },
]

const STORAGE_KEY = 'la-theme'
const current = ref<ThemeName>('sand')

function apply(name: ThemeName) {
  current.value = name
  if (typeof document !== 'undefined') {
    document.documentElement.dataset.theme = name
  }
}

function init() {
  let saved: string | null = null
  try {
    saved = localStorage.getItem(STORAGE_KEY)
  } catch {
    saved = null
  }
  const found = THEMES.find((t) => t.key === saved)
  apply(found ? found.key : 'sand')
}

watch(current, (v) => {
  try {
    localStorage.setItem(STORAGE_KEY, v)
  } catch {
    /* 隐私模式下忽略 */
  }
})

export function useTheme() {
  return { current, THEMES, apply, init }
}
