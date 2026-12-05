<template>
  <span
    class="ai-status-badge"
    :class="`ai-status-badge--${resolvedTone}`"
    :title="label"
  >
    <span class="ai-status-badge__dot" aria-hidden="true" />
    <span class="ai-status-badge__text"><slot>{{ label }}</slot></span>
  </span>
</template>

<script setup>
import { computed } from 'vue';

/**
 * 状态语义徽标：全站四类运行状态共用一套样式（B11-3）。
 * tone 由调用方按业务枚举映射后传入，组件不内置业务枚举与文案。
 */
const props = defineProps({
  // defineProps 会被提升到 setup 之外，校验器只能内联字面量
  tone: {
    type: String,
    default: 'running',
    validator: (v) => ['running', 'success', 'danger', 'warning'].includes(v)
  },
  /** 状态文案（原始枚举值或本地化文案），由调用方传入 */
  label: { type: String, default: '' }
});

const TONES = ['running', 'success', 'danger', 'warning'];
const resolvedTone = computed(() => (TONES.includes(props.tone) ? props.tone : 'running'));
</script>

<style scoped>
.ai-status-badge {
  display: inline-flex;
  align-items: center;
  gap: var(--ai-space-1);
  padding: 1px var(--ai-space-2);
  border: 1px solid transparent;
  border-radius: var(--ai-radius-pill);
  font-size: var(--ai-font-size-xs);
  font-weight: var(--ai-font-weight-medium);
  line-height: var(--ai-line-height-base);
  white-space: nowrap;
}

.ai-status-badge__dot {
  width: var(--ai-status-dot-size);
  height: var(--ai-status-dot-size);
  border-radius: var(--ai-radius-pill);
  background: currentColor;
}

.ai-status-badge--running {
  color: var(--ai-color-info);
  background: color-mix(in srgb, var(--ai-color-info) 10%, var(--ai-bg-card));
  border-color: color-mix(in srgb, var(--ai-color-info) 28%, var(--ai-border-card));
}

.ai-status-badge--running .ai-status-badge__dot {
  animation: ai-status-badge-breathe 1.4s var(--ai-ease-standard, ease-in-out) infinite;
}

.ai-status-badge--success {
  color: var(--ai-color-success-ink);
  background: color-mix(in srgb, var(--ai-color-success) 12%, var(--ai-bg-card));
  border-color: color-mix(in srgb, var(--ai-color-success) 30%, var(--ai-border-card));
}

.ai-status-badge--danger {
  color: var(--ai-color-danger-ink);
  background: var(--ai-bg-danger-soft);
  border-color: var(--ai-border-danger-soft);
}

.ai-status-badge--warning {
  color: var(--ai-color-warning-ink);
  background: var(--ai-bg-warning-soft);
  border-color: color-mix(in srgb, var(--ai-color-warning-strong) 35%, var(--ai-border-card));
}

@keyframes ai-status-badge-breathe {
  0%,
  100% {
    opacity: 1;
  }

  50% {
    opacity: 0.35;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ai-status-badge--running .ai-status-badge__dot {
    animation: none;
  }
}
</style>
