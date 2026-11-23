import { ref } from 'vue'

export default function useCountUp(initial = 0, duration = 900) {
  const display = ref(String(initial))

  function start(target) {
    const end = Number(target) || 0
    const startAt = performance.now()
    const from = Number(String(display.value).replace(/,/g, '')) || 0

    function frame(now) {
      const progress = Math.min(1, (now - startAt) / duration)
      const eased = 1 - (1 - progress) ** 3
      const value = Math.round(from + (end - from) * eased)
      display.value = value.toLocaleString('zh-CN')
      if (progress < 1) requestAnimationFrame(frame)
    }

    requestAnimationFrame(frame)
  }

  return { display, start }
}
