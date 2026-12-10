<template>
  <el-date-picker
    v-if="!isMobile"
    :model-value="modelValue"
    :type="type"
    :range-separator="rangeSeparator"
    :start-placeholder="startPlaceholder"
    :end-placeholder="endPlaceholder"
    :value-format="valueFormat"
    :clearable="clearable"
    v-bind="$attrs"
    @update:model-value="emit('update:modelValue', $event)"
  />
  <div v-else class="ai-mobile-date-range">
    <el-date-picker
      :model-value="startVal"
      :type="singleType"
      :placeholder="startPlaceholder"
      :value-format="valueFormat"
      :clearable="clearable"
      class="ai-mobile-date-range__item"
      @update:model-value="onStartChange"
    />
    <el-date-picker
      :model-value="endVal"
      :type="singleType"
      :placeholder="endPlaceholder"
      :value-format="valueFormat"
      :clearable="clearable"
      class="ai-mobile-date-range__item"
      @update:model-value="onEndChange"
    />
  </div>
</template>

<script setup>
import { computed } from 'vue';
import { useIsMobile } from '../composables/useIsMobile';

defineOptions({ inheritAttrs: false });

const props = defineProps({
  modelValue: { type: Array, default: null },
  type: { type: String, default: 'datetimerange' },
  rangeSeparator: { type: String, default: '至' },
  startPlaceholder: { type: String, default: '开始时间' },
  endPlaceholder: { type: String, default: '结束时间' },
  valueFormat: { type: String, default: 'YYYY-MM-DD HH:mm:ss' },
  clearable: { type: Boolean, default: true }
});

const emit = defineEmits(['update:modelValue']);
const { isMobile } = useIsMobile();

const singleType = computed(() => (props.type === 'daterange' ? 'date' : 'datetime'));
const startVal = computed(() => (Array.isArray(props.modelValue) ? props.modelValue[0] || null : null));
const endVal = computed(() => (Array.isArray(props.modelValue) ? props.modelValue[1] || null : null));

function onStartChange(val) {
  const nextEnd = endVal.value;
  if (!val && !nextEnd) {
    emit('update:modelValue', null);
    return;
  }
  emit('update:modelValue', [val || '', nextEnd || '']);
}

function onEndChange(val) {
  const nextStart = startVal.value;
  if (!nextStart && !val) {
    emit('update:modelValue', null);
    return;
  }
  emit('update:modelValue', [nextStart || '', val || '']);
}
</script>

<style scoped>
.ai-mobile-date-range {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.ai-mobile-date-range :deep(.el-date-editor.el-input) {
  width: 100%;
}
</style>
