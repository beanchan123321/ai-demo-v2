<template>
  <el-dialog
    :model-value="modelValue"
    title="审批记录"
    width="680px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-table
      :data="records"
      empty-text="暂无审批记录"
    >
      <el-table-column
        label="操作人"
        width="130"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          {{ row.operatorName || row.operatorId || '-' }}
        </template>
      </el-table-column>
      <el-table-column
        label="操作动作"
        width="110"
        align="center"
      >
        <template #default="{ row }">
          <el-tag
            :type="actionMeta(row.action).tag"
            size="small"
          >
            {{ actionMeta(row.action).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        label="状态流转"
        width="160"
      >
        <template #default="{ row }">
          {{ statusLabel(row.fromStatus) }} → {{ statusLabel(row.toStatus) }}
        </template>
      </el-table-column>
      <el-table-column
        prop="comment"
        label="审批意见"
        min-width="140"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          {{ row.comment || '-' }}
        </template>
      </el-table-column>
      <el-table-column
        label="操作时间"
        width="170"
      >
        <template #default="{ row }">
          {{ formatDateTime(row.createdAt) }}
        </template>
      </el-table-column>
    </el-table>
  </el-dialog>
</template>

<script setup>
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { actionMeta, statusLabel } from '../utils/status';

defineProps({
  modelValue: { type: Boolean, default: false },
  records: { type: Array, default: () => [] }
});

const emit = defineEmits(['update:modelValue']);
</script>
