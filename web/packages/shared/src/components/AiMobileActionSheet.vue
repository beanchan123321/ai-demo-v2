<template>
  <el-drawer
    :model-value="modelValue"
    direction="btt"
    size="auto"
    :with-header="false"
    :lock-scroll="true"
    append-to-body
    class="ai-mobile-sheet ai-mobile-action-sheet"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ai-action-sheet">
      <div v-if="title" class="ai-action-sheet__title">{{ title }}</div>
      <div class="ai-action-sheet__list">
        <button
          v-for="(item, idx) in actions"
          :key="item.key ?? item.id ?? item.label ?? idx"
          type="button"
          class="ai-action-sheet__item"
          :class="{ 'is-danger': item.danger, 'is-disabled': item.disabled }"
          :disabled="!!item.disabled"
          @click="onSelect(item)"
        >
          <span>{{ item.label }}</span>
          <span v-if="item.disabled && item.disabledReason" class="ai-action-sheet__reason">
            {{ item.disabledReason }}
          </span>
        </button>
      </div>
      <button
        type="button"
        class="ai-action-sheet__cancel"
        @click="emit('update:modelValue', false)"
      >
        取消
      </button>
    </div>
  </el-drawer>
</template>

<script setup>
defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '' },
  actions: { type: Array, default: () => [] }
});

const emit = defineEmits(['update:modelValue', 'select']);

function onSelect(item) {
  if (item.disabled) return;
  emit('select', item);
  emit('update:modelValue', false);
}
</script>

<style scoped>
.ai-action-sheet {
  display: flex;
  flex-direction: column;
  padding: 8px 16px calc(12px + env(safe-area-inset-bottom));
  background: var(--ai-bg-card);
}

.ai-action-sheet__title {
  padding: 8px 4px 12px;
  font-size: 13px;
  color: var(--ai-text-secondary);
  text-align: center;
  border-bottom: 1px solid var(--ai-border-light);
}

.ai-action-sheet__list {
  display: flex;
  flex-direction: column;
}

.ai-action-sheet__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 48px;
  padding: 10px 12px;
  background: transparent;
  border: none;
  border-bottom: 1px solid var(--ai-border-light);
  font-size: 16px;
  color: var(--ai-text-primary);
  cursor: pointer;
}

.ai-action-sheet__item:last-child {
  border-bottom: none;
}

.ai-action-sheet__item.is-danger {
  color: var(--ai-color-danger);
}

.ai-action-sheet__item.is-disabled {
  color: var(--ai-text-muted);
  cursor: not-allowed;
}

.ai-action-sheet__reason {
  margin-top: 2px;
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.ai-action-sheet__cancel {
  margin-top: 8px;
  min-height: 48px;
  border: none;
  border-radius: var(--ai-radius-md, 8px);
  background: var(--ai-bg-faint);
  font-size: 16px;
  font-weight: 500;
  color: var(--ai-text-regular);
  cursor: pointer;
}
</style>
