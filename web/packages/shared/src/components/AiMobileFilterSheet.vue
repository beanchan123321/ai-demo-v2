<template>
  <el-drawer
    :model-value="modelValue"
    :title="title"
    direction="btt"
    size="82dvh"
    :lock-scroll="true"
    append-to-body
    class="ai-mobile-filter-sheet"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ai-filter-sheet__body">
      <slot />
    </div>
    <template #footer>
      <div class="ai-filter-sheet__footer">
        <el-button @click="onReset">重置</el-button>
        <el-button class="ai-btn-primary" @click="onConfirm">确认</el-button>
      </div>
    </template>
  </el-drawer>
</template>

<script setup>
defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '筛选条件' }
});

const emit = defineEmits(['update:modelValue', 'reset', 'confirm']);

function onReset() {
  emit('reset');
  emit('update:modelValue', false);
}

function onConfirm() {
  emit('confirm');
  emit('update:modelValue', false);
}
</script>

<style scoped>
.ai-filter-sheet__body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.ai-filter-sheet__footer {
  display: flex;
  gap: 10px;
  padding-bottom: env(safe-area-inset-bottom);
}

.ai-filter-sheet__footer > .el-button {
  flex: 1;
  min-height: 44px;
}
</style>
