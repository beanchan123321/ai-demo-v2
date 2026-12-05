<template>
  <div
    class="ai-empty-state"
    :class="{ 'ai-empty-state--compact': compact }"
    role="status"
  >
    <el-empty
      :description="description"
      :image-size="resolvedImageSize"
    >
      <template v-if="$slots.actions">
        <div class="ai-empty-state__actions">
          <slot name="actions" />
        </div>
      </template>
      <slot />
    </el-empty>
  </div>
</template>

<script setup>
import { computed } from 'vue';

const props = defineProps({
  /** 空态主文案：由调用方传入业务文案，组件不内置业务名词 */
  description: { type: String, default: '暂无数据' },
  imageSize: { type: [Number, String], default: 0 },
  /** 紧凑模式：表格/弹窗内嵌时收敛上下留白 */
  compact: { type: Boolean, default: false }
});

const resolvedImageSize = computed(() => {
  if (props.imageSize) return props.imageSize;
  return props.compact ? 56 : 80;
});
</script>

<style scoped>
.ai-empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--ai-space-6) var(--ai-space-4);
}

.ai-empty-state--compact {
  padding: var(--ai-space-3) var(--ai-space-2);
}

.ai-empty-state :deep(.el-empty) {
  padding: 0;
}

.ai-empty-state :deep(.el-empty__description p) {
  margin: 0;
  font-size: var(--ai-font-size-base);
  line-height: var(--ai-line-height-base);
  color: var(--ai-text-secondary);
}

.ai-empty-state--compact :deep(.el-empty__description p) {
  font-size: var(--ai-font-size-sm);
}

.ai-empty-state__actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--ai-space-2);
  margin-top: var(--ai-space-3);
}
</style>
