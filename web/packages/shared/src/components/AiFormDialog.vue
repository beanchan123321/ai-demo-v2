<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    :width="resolvedWidth"
    class="ai-dialog"
    append-to-body
    :close-on-click-modal="false"
    :close-on-press-escape="false"
    :before-close="handleBeforeClose"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <slot />
    <template #footer>
      <slot name="footer">
        <div class="ai-form-dialog__footer">
          <el-button
            :disabled="saving"
            @click="requestClose"
          >
            {{ cancelText }}
          </el-button>
          <el-button
            class="ai-btn-primary"
            :class="{ 'is-loading': saving }"
            :loading="saving"
            :disabled="saving || submitDisabled"
            @click="emit('submit')"
          >
            {{ submitLabelText }}
          </el-button>
        </div>
      </slot>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed } from 'vue';

const WIDTH_MAP = {
  sm: 'min(92vw, 480px)',
  md: 'min(92vw, 640px)',
  lg: 'min(92vw, 780px)'
};

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '' },
  width: { type: [String, Number], default: 'md' },
  saving: { type: Boolean, default: false },
  saved: { type: Boolean, default: false },
  submitDisabled: { type: Boolean, default: false },
  submitText: { type: String, default: '保存' },
  cancelText: { type: String, default: '取消' },
  dirtyGuard: { type: Object, default: null },
  beforeClose: { type: Function, default: null }
});

const emit = defineEmits(['update:modelValue', 'submit', 'cancel']);

const resolvedWidth = computed(() => WIDTH_MAP[props.width] ?? props.width);

const submitLabelText = computed(() => {
  if (props.saving) return '保存中…';
  if (props.saved) return '✓ 已保存';
  return props.submitText;
});

function closeNow(done) {
  if (typeof done === 'function') done();
  else emit('update:modelValue', false);
  emit('cancel');
}

function handleBeforeClose(done) {
  if (props.saving) return;
  if (typeof props.beforeClose === 'function') {
    props.beforeClose(done);
    return;
  }
  if (props.dirtyGuard && typeof props.dirtyGuard.confirmDiscard === 'function') {
    props.dirtyGuard.confirmDiscard(() => closeNow(done));
    return;
  }
  closeNow(done);
}

function requestClose() {
  handleBeforeClose();
}
</script>

<style scoped>
.ai-form-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
