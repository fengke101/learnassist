import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { DocQuery, DocSortKey, DocStatus, DocType } from '@/types/models'

/**
 * 文档库的筛选状态。以路由 query 为唯一来源，
 * 主区（DocsView）与侧栏（SidebarDocs）共享同一份，改动互相同步。
 */
export function useDocFilters() {
  const route = useRoute()
  const router = useRouter()

  function qs(key: string): string | undefined {
    const v = route.query[key]
    return typeof v === 'string' && v.length ? v : undefined
  }

  const query = computed<DocQuery>(() => ({
    type: qs('type') as DocType | undefined,
    courseId: qs('course') ? Number(qs('course')) : undefined,
    concept: qs('concept'),
    status: qs('status') as DocStatus | undefined,
    keyword: qs('q'),
    sort: (qs('sort') as DocSortKey) || 'updated',
    page: Number(qs('page') || 1),
    size: Number(qs('size') || 12),
  }))

  /** 更新 query。除翻页外，任何筛选变化都回到第一页 */
  function setQuery(patch: Record<string, string | undefined>) {
    const next: Record<string, string> = {}
    for (const [k, v] of Object.entries(route.query)) {
      if (typeof v === 'string' && v) next[k] = v
    }
    for (const [k, v] of Object.entries(patch)) {
      if (v === undefined || v === '') delete next[k]
      else next[k] = v
    }
    if (!('page' in patch)) delete next.page
    void router.replace({ query: next })
  }

  function clearAll() {
    void router.replace({ query: {} })
  }

  const hasFilter = computed(
    () =>
      !!query.value.keyword ||
      !!query.value.type ||
      !!query.value.courseId ||
      !!query.value.concept ||
      !!query.value.status,
  )

  /** 当前是否处在某个具体筛选下，用于侧栏高亮 */
  function isActive(patch: { type?: DocType; courseId?: number; status?: DocStatus; concept?: string }) {
    if (patch.type !== undefined && query.value.type !== patch.type) return false
    if (patch.courseId !== undefined && query.value.courseId !== patch.courseId) return false
    if (patch.status !== undefined && query.value.status !== patch.status) return false
    if (patch.concept !== undefined && query.value.concept !== patch.concept) return false
    if (
      patch.type === undefined &&
      patch.courseId === undefined &&
      patch.status === undefined &&
      patch.concept === undefined
    ) {
      return !query.value.type && !query.value.courseId && !query.value.status && !query.value.concept
    }
    return true
  }

  return { query, setQuery, clearAll, hasFilter, isActive }
}
