<template>
  <el-drawer
    :model-value="modelValue"
    title="审批记录"
    class="ai-drawer"
    size="720px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-table
      :data="records"
      border
      class="ai-table"
      style="width: 100%"
      empty-text="暂无审批记录"
    >
      <el-table-column
        label="审批人"
        width="110"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          {{ row.operatorName || row.operatorId || '-' }}
        </template>
      </el-table-column>
      <el-table-column
        label="操作动作"
        width="100"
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
        width="150"
        align="center"
      >
        <template #default="{ row }">
          {{ statusLabel(row.fromStatus) }} → {{ statusLabel(row.toStatus) }}
        </template>
      </el-table-column>
      <el-table-column
        prop="comment"
        label="审批记录/意见"
        min-width="180"
      >
        <template #default="{ row }">
          {{ row.comment || '-' }}
        </template>
      </el-table-column>
      <el-table-column
        label="操作时间"
        width="165"
        align="center"
      >
        <template #default="{ row }">
          <span class="ai-kpi-num">{{ formatDateTime(row.createdAt) }}</span>
        </template>
      </el-table-column>
    </el-table>
  </el-drawer>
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
