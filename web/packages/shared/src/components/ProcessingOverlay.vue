<template>
  <transition name="overlay-fade">
    <div
      v-if="processingState.visible"
      class="processing-overlay"
      role="status"
      aria-live="polite"
    >
      <div class="processing-card glass">
        <span class="processing-ring" />
        <p>{{ processingState.text || '处理中，请稍候…' }}</p>
        <small>操作完成后将自动关闭</small>
      </div>
    </div>
  </transition>
</template>

<script setup>
import { processingState } from '../processing'
</script>

<style scoped>
.processing-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgb(15 23 42 / 18%);
  backdrop-filter: blur(2px);
}

.processing-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 26px 34px;
  border-radius: 16px;
  box-shadow: 0 30px 60px -30px rgb(15 23 42 / 55%);
}

.processing-card p {
  margin: 6px 0 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--ink-900);
}

.processing-card small {
  font-size: 11px;
  color: var(--ink-400);
}

.processing-ring {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 3px solid rgb(37 99 235 / 18%);
  border-top-color: var(--brand-500);
  animation: ring-spin 0.8s linear infinite;
}

@keyframes ring-spin {
  to { transform: rotate(360deg); }
}

.overlay-fade-enter-active,
.overlay-fade-leave-active {
  transition: opacity 0.18s ease;
}

.overlay-fade-enter-from,
.overlay-fade-leave-to {
  opacity: 0;
}
</style>
