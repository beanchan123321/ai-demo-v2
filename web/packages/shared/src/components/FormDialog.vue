<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    :width="width"
    class="form-dialog"
    append-to-body
    :close-on-click-modal="false"
    @update:model-value="onVisibleChange"
    @closed="$emit('closed')"
  >
    <div class="form-dialog__body">
      <slot />
    </div>
    <template #footer>
      <div class="form-dialog__footer">
        <el-button @click="requestClose">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="loading"
          @click="$emit('submit')"
        >
          {{ confirmText }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { ElMessageBox } from 'element-plus'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '编辑' },
  width: { type: String, default: '620px' },
  confirmText: { type: String, default: '确定' },
  loading: { type: Boolean, default: false },
  dirty: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'submit', 'closed'])

async function confirmDiscard() {
  if (!props.dirty) return true
  try {
    await ElMessageBox.confirm('当前修改尚未保存，关闭后将丢失，确定关闭吗？', '未保存修改', {
      type: 'warning',
      confirmButtonText: '关闭',
      cancelButtonText: '继续编辑'
    })
    return true
  } catch {
    return false
  }
}

async function requestClose() {
  if (await confirmDiscard()) emit('update:modelValue', false)
}

async function onVisibleChange(visible) {
  if (!visible && !(await confirmDiscard())) return
  emit('update:modelValue', visible)
}
</script>

<style>
.form-dialog {
  max-height: 85vh;
  display: flex;
  flex-direction: column;
}

.form-dialog .el-dialog__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.form-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
