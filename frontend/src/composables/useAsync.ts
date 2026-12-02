import { onMounted, ref, type Ref } from 'vue'

/**
 * 统一的异步取数封装：组件只关心 data / loading / error 三态，
 * 不再自己写 try-catch 与 onMounted 样板。
 */
export function useAsync<T>(loader: () => Promise<T>, initial: T) {
  const data = ref(initial) as Ref<T>
  const loading = ref(true)
  const error = ref('')

  async function run() {
    loading.value = true
    error.value = ''
    try {
      data.value = await loader()
    } catch (e) {
      error.value = e instanceof Error ? e.message : '加载失败'
    } finally {
      loading.value = false
    }
  }

  onMounted(run)

  return { data, loading, error, reload: run }
}
