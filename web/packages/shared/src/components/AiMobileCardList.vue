<template>
  <div class="ai-mobile-list-wrap" v-loading="loading">
    <div v-if="selectable && data.length > 0" class="ai-mobile-list__toolbar">
      <span class="ai-mobile-list__count">共 {{ total || data.length }} 条</span>
      <el-button
        size="small"
        :type="batchMode ? 'primary' : 'default'"
        @click="toggleBatchMode"
      >
        {{ batchMode ? '退出批量' : '批量管理' }}
      </el-button>
    </div>

    <AiEmptyState
      v-if="data.length === 0"
      :description="emptyText"
      compact
    />

    <div v-else class="ai-mobile-card-list">
      <div
        v-for="(row, idx) in data"
        :key="getRowKey(row, idx)"
        class="ai-mobile-card"
        @click="emit('row-click', row)"
      >
        <div class="ai-mobile-card__head">
          <div class="ai-mobile-card__title-wrap">
            <el-checkbox
              v-if="batchMode"
              :model-value="isSelected(row, idx)"
              @click.stop
              @change="toggleRowSelection(row, idx)"
            />
            <slot name="title" :row="row" :index="idx">
              <span class="ai-mobile-card__title">{{ resolveTitle(row) }}</span>
            </slot>
          </div>
          <div class="ai-mobile-card__status">
            <slot name="status" :row="row" :index="idx">
              <el-tag
                v-if="resolveStatus(row)"
                size="small"
                :type="resolveStatus(row).type || 'info'"
              >
                {{ resolveStatus(row).label }}
              </el-tag>
            </slot>
          </div>
        </div>

        <div class="ai-mobile-card__body">
          <slot name="body" :row="row" :index="idx">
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

        <div
          v-if="typeof rowActions === 'function' || $slots.actions"
          class="ai-mobile-card__footer"
          @click.stop
        >
          <slot name="actions" :row="row" :index="idx">
            <AiTableActions
              :actions="rowActions(row, idx)"
              :max-visible="2"
            />
          </slot>
        </div>
      </div>
    </div>

    <div
      v-if="showPagination && (!hideOnSinglePage || totalPages > 1)"
      class="ai-mobile-pagination"
    >
      <el-button
        :disabled="pageNum <= 1"
        @click="goPage(pageNum - 1)"
      >
        上一页
      </el-button>
      <span class="ai-mobile-pagination__info">{{ pageNum }} / {{ totalPages }}</span>
      <el-button
        :disabled="pageNum >= totalPages"
        @click="goPage(pageNum + 1)"
      >
        下一页
      </el-button>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue';
import AiEmptyState from './AiEmptyState.vue';
import AiTableActions from './AiTableActions.vue';

const props = defineProps({
  data: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  emptyText: { type: String, default: '暂无数据' },
  rowKey: { type: String, default: 'id' },
  titleProp: { type: [String, Function], default: '' },
  statusProp: { type: [String, Function], default: '' },
  fields: { type: Array, default: () => [] },
  rowActions: { type: Function, default: null },
  selectable: { type: Boolean, default: false },
  showPagination: { type: Boolean, default: true },
  pageNum: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  total: { type: Number, default: 0 },
  hideOnSinglePage: { type: Boolean, default: false }
});

const emit = defineEmits(['selection-change', 'row-click', 'update:pageNum', 'page-change']);

const batchMode = ref(false);
const selectedKeys = ref(new Set());

const totalPages = computed(() => Math.max(1, Math.ceil((props.total || 0) / Math.max(1, props.pageSize || 10))));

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

function resolveTitle(row) {
  if (typeof props.titleProp === 'function') return props.titleProp(row) ?? '—';
  if (props.titleProp && row?.[props.titleProp] != null) return row[props.titleProp];
  return row?.name || row?.title || row?.username || row?.menuName || row?.roleName || row?.permName || row?.id || '—';
}

function resolveStatus(row) {
  if (typeof props.statusProp === 'function') return props.statusProp(row);
  if (props.statusProp && row?.[props.statusProp] != null) {
    return { label: String(row[props.statusProp]), type: 'info' };
  }
  return null;
}

function resolveFields(row) {
  if (Array.isArray(props.fields) && props.fields.length > 0) {
    return props.fields.slice(0, 5);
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

function goPage(nextPage) {
  if (nextPage < 1 || nextPage > totalPages.value || nextPage === props.pageNum) return;
  emit('update:pageNum', nextPage);
  emit('page-change', nextPage);
}
</script>

<style scoped>
.ai-mobile-list-wrap {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.ai-mobile-list__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ai-mobile-list__count {
  font-size: 13px;
  color: var(--ai-text-secondary);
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
  padding-top: 4px;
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
