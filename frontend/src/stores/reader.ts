import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { documentApi } from '@/api/modules/document'
import { errorText } from '@/utils/feedback'
import type { DocumentContent, DocumentItem } from '@/types/models'

/**
 * 当前正在阅读的文档。阅读器主区与侧栏目录共用这一份，
 * 避免同一个内容接口被请求两次。
 */
export const useReaderStore = defineStore('reader', () => {
  const doc = ref<DocumentItem | null>(null)
  const content = ref<DocumentContent | null>(null)
  const loading = ref(false)
  const error = ref('')
  const currentId = ref<number | null>(null)

  const hasContent = computed(() => !!doc.value && !!content.value)

  async function load(id: number, force = false) {
    if (!force && currentId.value === id && doc.value) return
    currentId.value = id
    loading.value = true
    error.value = ''
    doc.value = null
    content.value = null
    try {
      const [d, c] = await Promise.all([documentApi.get(id), documentApi.content(id)])
      doc.value = d
      content.value = c
    } catch (e) {
      error.value = errorText(e)
    } finally {
      loading.value = false
    }
  }

  async function reload() {
    if (currentId.value != null) await load(currentId.value, true)
  }

  function reset() {
    doc.value = null
    content.value = null
    error.value = ''
    loading.value = false
    currentId.value = null
  }

  return { doc, content, loading, error, hasContent, load, reload, reset }
})
