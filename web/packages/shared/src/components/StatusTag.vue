<template>
  <span
    class="status-tag"
    :class="`tone-${resolved.tone}`"
  >
    <i class="dot" />{{ resolved.label }}
  </span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  value: { type: [String, Number, Boolean], default: '' },
  label: { type: String, default: '' },
  tone: { type: String, default: '' },
  map: { type: Object, default: () => ({}) }
})

const presets = {
  1: { label: '启用', tone: 'success' },
  0: { label: '停用', tone: 'neutral' },
  true: { label: '启用', tone: 'success' },
  false: { label: '停用', tone: 'neutral' },
  success: { label: '成功', tone: 'success' },
  failed: { label: '失败', tone: 'danger' },
  running: { label: '运行中', tone: 'info' },
  pending: { label: '待执行', tone: 'warning' },
  online: { label: '在线', tone: 'success' },
  offline: { label: '离线', tone: 'neutral' }
}

const resolved = computed(() => {
  const custom = props.map?.[props.value]
  if (custom) return typeof custom === 'string' ? { label: custom, tone: 'info' } : custom
  if (props.label) return { label: props.label, tone: props.tone || 'info' }
  return presets[props.value] || { label: String(props.value ?? '-'), tone: 'neutral' }
})
</script>

<style scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentcolor;
}

.tone-success { color: var(--success-strong); background: var(--success-soft); }
.tone-warning { color: var(--warning-strong); background: var(--warning-soft); }
.tone-danger { color: var(--danger-strong); background: var(--danger-soft); }
.tone-info { color: var(--info-strong); background: var(--info-soft); }
.tone-ai { color: var(--ai-strong); background: var(--ai-soft); }
.tone-neutral { color: var(--neutral-strong); background: var(--neutral-soft); }
</style>
