<template>
  <div
    class="ai-loading-state"
    :class="`ai-loading-state--${variant}`"
    role="status"
    aria-live="polite"
    :aria-label="label"
  >
    <div
      v-if="variant === 'table'"
      class="ai-loading-state__head ai-shimmer"
    />
    <div
      v-for="row in rows"
      :key="row"
      class="ai-loading-state__row"
      :class="{ 'ai-shimmer': animated }"
    >
      <span
        v-if="variant === 'card'"
        class="ai-loading-state__thumb ai-shimmer"
      />
      <span class="ai-loading-state__line" />
      <span
        v-if="variant !== 'card'"
        class="ai-loading-state__line ai-loading-state__line--short"
      />
    </div>
    <span class="ai-visually-hidden">{{ label }}</span>
  </div>
</template>

<script setup>
defineProps({
  /** table=表头+行；card=缩略图+两行；list/block=纯行骨架 */
  variant: {
    type: String,
    default: 'table',
    validator: value => ['table', 'card', 'list', 'block'].includes(value)
  },
  rows: { type: Number, default: 6 },
  animated: { type: Boolean, default: true },
  /** 读屏提示文案，由调用方传入 */
  label: { type: String, default: '正在加载' }
});
</script>

<style scoped>
.ai-loading-state {
  display: flex;
  flex-direction: column;
  gap: var(--ai-space-2);
  width: 100%;
}

.ai-loading-state__head {
  height: var(--ai-sidebar-item-height);
  border-radius: var(--ai-radius-sm);
}

.ai-loading-state__row {
  display: flex;
  align-items: center;
  gap: var(--ai-space-3);
  min-height: 32px;
  padding: var(--ai-space-1) 0;
  border-radius: var(--ai-radius-sm);
}

.ai-loading-state__line {
  flex: 1 1 auto;
  height: 12px;
  border-radius: var(--ai-radius-pill);
  background: var(--ai-bg-soft);
}

.ai-loading-state__line--short {
  flex: 0 0 32%;
}

.ai-loading-state__thumb {
  flex: none;
  width: 48px;
  height: 48px;
  border-radius: var(--ai-radius-sm);
}

.ai-loading-state--card {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: var(--ai-space-4);
}

.ai-loading-state--card .ai-loading-state__row {
  flex-direction: column;
  align-items: stretch;
  gap: var(--ai-space-2);
  padding: var(--ai-space-4);
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-md);
  background: var(--ai-bg-card);
}

.ai-loading-state--card .ai-loading-state__thumb {
  width: 100%;
  height: 72px;
}

.ai-visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: -1px;
  padding: 0;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
  border: 0;
}
</style>
