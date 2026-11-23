// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控列表查询状态：300ms 延迟 loading、竞态/取消、三态与查询记忆（ADV-118）
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'

function readSaved(key) {
  if (!key) return null
  try {
    return JSON.parse(sessionStorage.getItem(key) || 'null')
  } catch {
    return null
  }
}

export default function useMonitorTable(storageKey, loader, initialQuery = {}, options = {}) {
  const { pageSize = 10, immediate = true } = options
  const saved = readSaved(storageKey) || {}
  const query = reactive({
    ...initialQuery,
    pageNum: Number(saved.pageNum) || 1,
    pageSize: Number(saved.pageSize) || pageSize
  })
  const list = ref([])
  const total = ref(0)
  const loading = ref(false)
  const error = ref('')

  let seq = 0
  let timer = null
  let controller = null
  let disposed = false

  function persist() {
    if (!storageKey) return
    try {
      sessionStorage.setItem(storageKey, JSON.stringify({ ...query }))
    } catch {
      /* 隐私模式下忽略查询记忆 */
    }
  }

  function clearLoadingTimer() {
    if (timer) clearTimeout(timer)
    timer = null
  }

  async function load(resetPage = false) {
    if (disposed) return
    if (resetPage) query.pageNum = 1
    const current = ++seq
    error.value = ''
    if (controller) controller.abort()
    controller = new AbortController()
    clearLoadingTimer()
    // 300ms 内完成的查询不闪 loading/骨架
    timer = setTimeout(() => {
      if (current === seq) loading.value = true
    }, 300)
    try {
      const res = await loader({ ...query }, { signal: controller.signal })
      if (current !== seq) return
      const data = res?.data ?? res ?? {}
      list.value = data.records ?? data.list ?? []
      total.value = Number(data.total ?? list.value.length)
    } catch (err) {
      if (current !== seq || err?.name === 'CanceledError' || err?.code === 'ERR_CANCELED') return
      error.value = err?.message || '加载失败，请稍后重试'
      list.value = []
      total.value = 0
    } finally {
      if (current === seq) {
        clearLoadingTimer()
        loading.value = false
        persist()
      }
    }
  }

  function reset() {
    Object.keys(query).forEach((key) => {
      if (key === 'pageNum') query.pageNum = 1
      else if (key === 'pageSize') query.pageSize = pageSize
      else query[key] = initialQuery[key] ?? ''
    })
    load()
  }

  if (immediate) onMounted(() => load())

  onBeforeUnmount(() => {
    disposed = true
    seq += 1
    clearLoadingTimer()
    if (controller) controller.abort()
  })

  return {
    loading,
    list,
    total,
    query,
    error,
    load,
    reset,
    search: () => load(true)
  }
}
