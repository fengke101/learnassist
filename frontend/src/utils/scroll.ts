/** 平滑滚动到页面内的某个锚点区块 */
export function scrollToSection(id: string): boolean {
  if (!id) return false
  const el = document.getElementById(id)
  if (!el) return false
  el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  return true
}
