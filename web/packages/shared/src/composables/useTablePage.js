import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'

export default function useTablePage(loader, initialQuery = {}, options = {}) {
  const { immediate = true, pageSize = 10 } = options
  const loading = ref(false)
  const list = ref([])
  const total = ref(0)
  const query = reactive({ pageNum: 1, pageSize, ...initialQuery })
  let requestSeq = 0
  let loadingTimer = null

  function showLoadingSoon() {
    // 快请求（<150ms）不闪烁；慢请求才显示表格局部 loading（V1 PRG-07 就近反馈）
    if (loadingTimer) clearTimeout(loadingTimer)
    loadingTimer = setTimeout(() => {
      loading.value = true
    }, 150)
  }

  function hideLoading() {
    if (loadingTimer) clearTimeout(loadingTimer)
    loadingTimer = null
    loading.value = false
  }

  async function load(resetPage = false) {
    if (resetPage) query.pageNum = 1
    const seq = ++requestSeq
    showLoadingSoon()
    try {
      const res = await loader({ ...query })
      if (seq !== requestSeq) return
      const data = res?.data ?? res ?? {}
      list.value = data.records ?? data.list ?? []
      total.value = Number(data.total ?? list.value.length)
    } finally {
      if (seq === requestSeq) hideLoading()
    }
  }

  function reset() {
    Object.keys(query).forEach((key) => {
      if (key === 'pageNum') query.pageNum = 1
      else if (key === 'pageSize') query.pageSize = pageSize
      else if (key in initialQuery) query[key] = initialQuery[key]
      else query[key] = ''
    })
    load()
  }

  if (immediate) onMounted(() => load())

  onBeforeUnmount(() => {
    if (loadingTimer) clearTimeout(loadingTimer)
  })

  return { loading, list, total, query, load, reset, search: () => load(true) }
}
