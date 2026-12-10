<template>
  <el-card
    shadow="never"
    class="ai-pro-table tm-card ai-card-tech"
  >
    <div
      v-if="$slots.toolbar || (isMobile && selectable && data.length > 0)"
      class="ai-pro-table__toolbar"
    >
      <slot name="toolbar" />
      <el-button
        v-if="isMobile && selectable && data.length > 0"
        size="small"
        :type="batchMode ? 'primary' : 'default'"
        class="ai-pro-table__batch-toggle"
        @click="toggleBatchMode"
      >
        {{ batchMode ? '退出批量' : '批量管理' }}
      </el-button>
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

    <!-- 桌面端（>= 768px）：保持原有 el-table -->
    <el-table
      v-else-if="!isMobile"
      v-bind="$attrs"
      :data="data"
      :max-height="maxHeight"
      class="tm-table ai-table"
      :class="{ 'ai-table-refreshing': loading }"
      @selection-change="emit('selection-change', $event)"
      @row-click="(row, col, ev) => emit('row-click', row, col, ev)"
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

    <!-- 移动端（< 768px）：单列三段式卡片流 -->
    <div
      v-else
      class="ai-mobile-card-list"
      :class="{ 'ai-table-refreshing': loading }"
    >
      <template v-if="data.length === 0">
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

      <div
        v-for="(row, idx) in data"
        v-else
        :key="getRowKey(row, idx)"
        class="ai-mobile-card"
        @click="emit('row-click', row)"
      >
        <!-- 顶行：勾选框(批量态) + 主标题 + 状态 -->
        <div class="ai-mobile-card__head">
          <div class="ai-mobile-card__title-wrap">
            <el-checkbox
              v-if="batchMode"
              :model-value="isSelected(row, idx)"
              @click.stop
              @change="toggleRowSelection(row, idx)"
            />
            <slot
              name="mobile-title"
              :row="row"
              :index="idx"
            >
              <span class="ai-mobile-card__title">{{ resolveMobileTitle(row) }}</span>
            </slot>
          </div>
          <div class="ai-mobile-card__status">
            <slot
              name="mobile-status"
              :row="row"
              :index="idx"
            >
              <el-tag
                v-if="resolveMobileStatus(row)"
                size="small"
                :type="resolveMobileStatus(row).type || 'info'"
              >
                {{ resolveMobileStatus(row).label }}
              </el-tag>
            </slot>
          </div>
        </div>

        <!-- 中区：3-5 个核心字段 -->
        <div class="ai-mobile-card__body">
          <slot
            name="mobile-card"
            :row="row"
            :index="idx"
          >
            <div
              v-for="field in resolveFields(row)"
              :key="field.prop || field.label"
              class="ai-mobile-card__field"
            >
              <span class="ai-mobile-card__label">{{ field.label }}</span>
              <span class="ai-mobile-card__value">{{ formatFieldValue(row, field) }}</span>
            </div>
          </slot>
        </div>

        <!-- 底行：行级操作（最多 2 个高频按钮 + 更多 ActionSheet） -->
        <div
          v-if="typeof rowActions === 'function'"
          class="ai-mobile-card__footer"
          @click.stop
        >
          <AiTableActions
            :actions="rowActions(row, idx)"
            :max-visible="2"
          />
        </div>
      </div>
    </div>

    <!-- 分页：桌面端完整 / 移动端精简 -->
    <div
      v-if="showPagination"
      class="ai-pro-table__pagination"
    >
      <el-pagination
        v-if="!isMobile"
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
      <div
        v-else-if="!hideOnSinglePage || totalPages > 1"
        class="ai-mobile-pagination"
      >
        <el-button
          :disabled="pageNum <= 1"
          @click="goMobilePage(pageNum - 1)"
        >
          上一页
        </el-button>
        <span class="ai-mobile-pagination__info">{{ pageNum }} / {{ totalPages }}</span>
        <el-button
          :disabled="pageNum >= totalPages"
          @click="goMobilePage(pageNum + 1)"
        >
          下一页
        </el-button>
      </div>
    </div>
  </el-card>
</template>

<script setup>
import { computed, ref, watch } from 'vue';
import { computeActionColumnWidth } from '../utils/tableActions';
import { useIsMobile } from '../composables/useIsMobile';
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
  maxVisibleActions: { type: [Number, String], default: 'auto' },
  selectable: { type: Boolean, default: false },
  rowKey: { type: String, default: 'id' },
  mobileTitleProp: { type: [String, Function], default: '' },
  mobileStatusProp: { type: [String, Function], default: '' },
  mobileFields: { type: Array, default: () => [] }
});

const emit = defineEmits([
  'retry',
  'update:pageNum',
  'update:pageSize',
  'page-change',
  'selection-change',
  'row-click'
]);

const { isMobile } = useIsMobile();
const batchMode = ref(false);
const selectedKeys = ref(new Set());

const totalPages = computed(() => Math.max(1, Math.ceil((props.total || 0) / Math.max(1, props.pageSize || 10))));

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

watch(() => props.data, () => {
  if (selectedKeys.value.size > 0) {
    selectedKeys.value = new Set();
    emit('selection-change', []);
  }
});

function getRowKey(row, idx) {
  return row?.[props.rowKey] ?? idx;
}

function toggleBatchMode() {
  batchMode.value = !batchMode.value;
  if (!batchMode.value) {
    selectedKeys.value = new Set();
    emit('selection-change', []);
  }
}

function isSelected(row, idx) {
  return selectedKeys.value.has(getRowKey(row, idx));
}

function toggleRowSelection(row, idx) {
  const key = getRowKey(row, idx);
  const next = new Set(selectedKeys.value);
  if (next.has(key)) next.delete(key);
  else next.add(key);
  selectedKeys.value = next;
  const rows = props.data.filter((item, i) => next.has(getRowKey(item, i)));
  emit('selection-change', rows);
}

function resolveMobileTitle(row) {
  if (typeof props.mobileTitleProp === 'function') return props.mobileTitleProp(row) ?? '—';
  if (props.mobileTitleProp && row?.[props.mobileTitleProp] != null) return row[props.mobileTitleProp];
  return row?.name || row?.title || row?.username || row?.docName || row?.ruleName || row?.id || '—';
}

function resolveMobileStatus(row) {
  if (typeof props.mobileStatusProp === 'function') return props.mobileStatusProp(row);
  if (props.mobileStatusProp && row?.[props.mobileStatusProp] != null) {
    return { label: String(row[props.mobileStatusProp]), type: 'info' };
  }
  return null;
}

function resolveFields(row) {
  if (Array.isArray(props.mobileFields) && props.mobileFields.length > 0) {
    return props.mobileFields.slice(0, 5);
  }
  if (!row || typeof row !== 'object') return [];
  const skip = new Set([props.rowKey, 'name', 'title', 'username', 'children']);
  return Object.keys(row)
    .filter(k => !skip.has(k) && row[k] !== null && typeof row[k] !== 'object')
    .slice(0, 4)
    .map(k => ({ label: k, prop: k }));
}

function formatFieldValue(row, field) {
  if (typeof field.formatter === 'function') return field.formatter(row) ?? '—';
  const val = row?.[field.prop];
  return val === null || val === undefined || val === '' ? '—' : String(val);
}

function onPageChange(val) {
  emit('update:pageNum', val);
}

function onSizeChange(val) {
  emit('update:pageSize', val);
}

function goMobilePage(nextPage) {
  if (nextPage < 1 || nextPage > totalPages.value || nextPage === props.pageNum) return;
  emit('update:pageNum', nextPage);
  emit('page-change');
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

.ai-pro-table__batch-toggle {
  margin-left: auto;
  min-height: 36px;
}

.ai-pro-table__pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.ai-mobile-card-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.ai-mobile-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 14px;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-md, 8px);
}

.ai-mobile-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ai-mobile-card__title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex: 1;
}

.ai-mobile-card__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--ai-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ai-mobile-card__status {
  flex-shrink: 0;
}

.ai-mobile-card__body {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ai-mobile-card__field {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 12px;
  font-size: 13px;
  line-height: 20px;
}

.ai-mobile-card__label {
  color: var(--ai-text-secondary);
  flex-shrink: 0;
}

.ai-mobile-card__value {
  color: var(--ai-text-body);
  text-align: right;
  overflow-wrap: anywhere;
}

.ai-mobile-card__footer {
  display: flex;
  justify-content: flex-end;
  padding-top: 8px;
  border-top: 1px solid var(--ai-border-light);
}

.ai-mobile-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 12px;
}

.ai-mobile-pagination > .el-button {
  min-height: 44px;
  min-width: 88px;
}

.ai-mobile-pagination__info {
  font-size: 14px;
  color: var(--ai-text-secondary);
  font-variant-numeric: tabular-nums;
}
</style>
