<template>
  <el-card
    shadow="never"
    class="ai-pro-table tm-card ai-card-tech"
  >
    <div
      v-if="$slots.toolbar"
      class="ai-pro-table__toolbar"
    >
      <slot name="toolbar" />
    </div>

    <div
      v-if="loading && !firstLoading"
      class="ai-topbar-progress"
    />

    <AiLoadingState
      v-if="firstLoading"
      variant="table"
      :rows="skeletonRows"
    />

    <AiEmptyState
      v-else-if="loadError"
      :description="loadError"
    >
      <template #actions>
        <el-button
          class="ai-btn-primary"
          @click="emit('retry')"
        >
          重试加载
        </el-button>
      </template>
    </AiEmptyState>

    <el-table
      v-else
      v-bind="$attrs"
      :data="data"
      :max-height="maxHeight"
      class="tm-table ai-table"
      :class="{ 'ai-table-refreshing': loading }"
    >
      <template #empty>
        <slot name="empty">
          <AiEmptyState
            :description="emptyText"
            compact
          >
            <template
              v-if="$slots['empty-actions']"
              #actions
            >
              <slot name="empty-actions" />
            </template>
          </AiEmptyState>
        </slot>
      </template>

      <slot />

      <el-table-column
        v-if="typeof rowActions === 'function'"
        :label="actionsLabel"
        :width="resolvedActionsWidth"
        fixed="right"
        align="center"
      >
        <template #default="scope">
          <AiTableActions
            :actions="rowActions(scope.row, scope.$index)"
            :max-visible="maxVisibleActions"
          />
        </template>
      </el-table-column>
    </el-table>

    <div
      v-if="showPagination"
      class="ai-pro-table__pagination"
    >
      <el-pagination
        :current-page="pageNum"
        :page-size="pageSize"
        :hide-on-single-page="hideOnSinglePage"
        :total="total"
        :page-sizes="pageSizes"
        :layout="paginationLayout"
        @update:current-page="onPageChange"
        @update:page-size="onSizeChange"
        @change="emit('page-change')"
      />
    </div>
  </el-card>
</template>

<script setup>
import { computed } from 'vue';
import { computeActionColumnWidth } from '../utils/tableActions';
import AiTableActions from './AiTableActions.vue';
import AiEmptyState from './AiEmptyState.vue';
import AiLoadingState from './AiLoadingState.vue';

defineOptions({ inheritAttrs: false });

const props = defineProps({
  data: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  firstLoading: { type: Boolean, default: false },
  loadError: { type: String, default: '' },
  emptyText: { type: String, default: '暂无数据' },
  skeletonRows: { type: Number, default: 6 },
  maxHeight: { type: [String, Number], default: 'calc(100vh - 280px)' },
  showPagination: { type: Boolean, default: true },
  pageNum: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  total: { type: Number, default: 0 },
  pageSizes: { type: Array, default: () => [10, 20, 50] },
  hideOnSinglePage: { type: Boolean, default: false },
  paginationLayout: { type: String, default: 'total, sizes, prev, pager, next' },
  rowActions: { type: Function, default: null },
  actionsLabel: { type: String, default: '操作' },
  actionsWidth: { type: [String, Number], default: 'auto' },
  maxVisibleActions: { type: [Number, String], default: 'auto' }
});

const resolvedActionsWidth = computed(() => {
  if (props.actionsWidth && props.actionsWidth !== 'auto') return props.actionsWidth;
  if (typeof props.rowActions !== 'function' || !props.data?.length) return 140;
  let maxW = 96;
  for (const row of props.data) {
    const w = computeActionColumnWidth(props.rowActions(row), { maxVisible: props.maxVisibleActions });
    if (w > maxW) maxW = w;
  }
  return maxW;
});

const emit = defineEmits(['retry', 'update:pageNum', 'update:pageSize', 'page-change']);

function onPageChange(val) {
  emit('update:pageNum', val);
}

function onSizeChange(val) {
  emit('update:pageSize', val);
}
</script>

<style scoped>
.ai-pro-table__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.ai-pro-table__pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
