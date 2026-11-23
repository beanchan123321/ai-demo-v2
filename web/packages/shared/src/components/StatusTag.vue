<template>
  <span
    class="status-tag"
    :class="[ `tone-${resolved.tone}`, { 'status-tag--sm': size === 'sm' } ]"
  >
    {{ resolved.label }}
  </span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  value: { type: [String, Number, Boolean], default: '' },
  label: { type: String, default: '' },
  tone: { type: String, default: '' },
  size: { type: String, default: '' },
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
/* Figma 47:460 状态胶囊：h24 / r4 / px9 / 12px 400 / 1px #e2e8f0 描边 / 无圆点；
   数据仓库 60:328 为 h20 / px7 紧凑变体（size="sm"） */
.status-tag {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  white-space: nowrap;
}

.status-tag--sm {
  height: 20px;
  padding: 0 7px;
}

.tone-success { color: var(--success-strong); background: var(--success-soft); }
.tone-warning { color: var(--warning-strong); background: var(--warning-soft); }
.tone-danger { color: var(--danger-strong); background: var(--danger-soft); }
.tone-info { color: var(--info-strong); background: var(--info-soft); }
.tone-ai { color: var(--ai-strong); background: var(--ai-soft); }
.tone-neutral { color: var(--ink-500); background: var(--neutral-soft); }
</style>
