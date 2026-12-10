<template>
  <div
    v-if="effectiveQuerySource"
    class="semantic-provenance-bar"
  >
    <el-popover
      placement="bottom-start"
      :width="380"
      trigger="click"
    >
      <template #reference>
        <el-tag
          :type="effectiveQuerySource === 'SEMANTIC' ? 'success' : 'info'"
          size="small"
          effect="light"
          class="provenance-badge"
        >
          {{ effectiveQuerySource === 'SEMANTIC' ? '标准指标·语义层' : '明细探索·数据集' }}
        </el-tag>
      </template>

      <div class="provenance-popover">
        <div class="provenance-section-title">
          口径溯源详情
        </div>
        <div
          v-if="metricDefs.length"
          class="provenance-list"
        >
          <div
            v-for="m in metricDefs"
            :key="m.code"
            class="provenance-item"
          >
            <div class="provenance-item-name">
              {{ m.name || m.code }}
              <span
                v-if="m.unit"
                class="provenance-unit"
              >({{ m.unit }})</span>
            </div>
            <div class="provenance-item-desc">
              {{ m.formulaDesc || '已发布标准指标' }}
            </div>
          </div>
        </div>
        <div
          v-if="appliedMql?.timeRange"
          class="provenance-meta-row"
        >
          时间范围：{{ appliedMql.timeRange.start || '-' }} ~ {{ appliedMql.timeRange.end || '-' }}
          <span v-if="appliedMql.timeRange.granularity">（{{ appliedMql.timeRange.granularity }}）</span>
        </div>
        <div
          v-if="appliedMql?.filters?.length"
          class="provenance-meta-row"
        >
          生效过滤：
          <span
            v-for="(f, idx) in appliedMql.filters"
            :key="idx"
            class="provenance-filter-chip"
          >
            {{ f.dimCode }} {{ f.op }} {{ formatFilterValue(f.value) }}
          </span>
        </div>
        <div
          v-if="ontologyBindings.length"
          class="provenance-meta-row"
        >
          本体对齐：
          <el-tag
            v-for="ob in ontologyBindings"
            :key="ob.dimCode"
            size="small"
            effect="plain"
            class="provenance-ont-tag"
          >
            {{ ob.dimCode }} → {{ ob.ontologyObjectCode }}
          </el-tag>
        </div>
      </div>
    </el-popover>

    <el-tag
      v-for="ob in ontologyBindings"
      :key="ob.dimCode"
      size="small"
      effect="plain"
      class="provenance-ont-tag"
    >
      本体: {{ ob.ontologyObjectCode }}
    </el-tag>

    <el-button
      v-if="drilldownCtx?.supported"
      link
      type="primary"
      size="small"
      @click="openDrilldownDrawer"
    >
      查看明细
    </el-button>

    <el-drawer
      v-model="drawerVisible"
      :title="`指标明细下钻：${drilldownCtx?.metricCode || ''}`"
      size="62%"
      append-to-body
    >
      <div
        v-if="drillError"
        class="drill-error"
      >
        <el-alert
          type="error"
          :title="drillError"
          show-icon
          :closable="false"
        />
      </div>
      <el-table
        v-loading="drillLoading"
        :data="drillRows"
        border
        stripe
        empty-text="暂无符合条件的明细记录"
      >
        <el-table-column
          v-for="col in drillColumns"
          :key="col"
          :prop="col"
          :label="col"
          min-width="130"
          show-overflow-tooltip
        />
      </el-table>
      <div class="drill-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          layout="prev, pager, next"
          :total="hasMore ? pageNum * pageSize + 1 : (pageNum - 1) * pageSize + drillRows.length"
          @current-change="fetchDrilldown"
        />
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue';
import request from '@web/shared/src/utils/request';

const props = defineProps({
  evidence: { type: Object, default: null }
});

const drawerVisible = ref(false);
const drillLoading = ref(false);
const drillError = ref('');
const drillRows = ref([]);
const drillColumns = ref([]);
const hasMore = ref(false);
const pageNum = ref(1);
const pageSize = ref(20);
let reqSeq = 0;

function formatFilterValue(val) {
  if (Array.isArray(val)) {
    return `[${val.join(', ')}]`;
  }
  return val;
}

const semanticMeta = computed(() => props.evidence?.semanticMeta || props.evidence || {});
const effectiveQuerySource = computed(() => semanticMeta.value?.querySource || null);
const appliedMql = computed(() => semanticMeta.value?.appliedMql || null);
const metricDefs = computed(() => semanticMeta.value?.metricDefinitions || []);
const drilldownCtx = computed(() => semanticMeta.value?.drilldownContext || null);
const ontologyBindings = computed(() => semanticMeta.value?.ontologyBindings || []);

async function openDrilldownDrawer() {
  drawerVisible.value = true;
  pageNum.value = 1;
  await fetchDrilldown();
}

async function fetchDrilldown() {
  if (!drilldownCtx.value?.metricCode) return;
  const seq = ++reqSeq;
  drillLoading.value = true;
  drillError.value = '';
  try {
    const res = await request({
      url: '/warehouse/semantic/query/drilldown',
      method: 'post',
      processing: false,
      data: {
        metricCode: drilldownCtx.value.metricCode,
        filters: (drilldownCtx.value.appliedFilters || []).map(f => ({
          dimCode: f.dimCode || f.field,
          op: f.op || 'EQ',
          value: f.value
        })),
        timeRange: drilldownCtx.value.timeRange
          ? {
              dimCode: drilldownCtx.value.timeRange.dimCode || drilldownCtx.value.timeRange.field,
              start: drilldownCtx.value.timeRange.start,
              end: drilldownCtx.value.timeRange.end
            }
          : null,
        pageNum: pageNum.value,
        pageSize: pageSize.value
      }
    });
    if (seq !== reqSeq) return;
    const payload = res && typeof res === 'object' && !Array.isArray(res) && 'code' in res && 'data' in res
      ? res.data
      : res;
    const rows = Array.isArray(payload?.data) ? payload.data : (Array.isArray(payload) ? payload : []);
    drillRows.value = rows;
    hasMore.value = Boolean(payload?.hasMore);
    const fieldNames = (payload?.fields || []).map(f => f.name).filter(Boolean);
    drillColumns.value = fieldNames.length ? fieldNames : (rows.length ? Object.keys(rows[0]) : []);
  } catch (err) {
    if (seq !== reqSeq) return;
    drillError.value = err?.message || '明细下钻查询失败';
    drillRows.value = [];
    hasMore.value = false;
  } finally {
    if (seq === reqSeq) {
      drillLoading.value = false;
    }
  }
}
</script>

<style scoped>
.semantic-provenance-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.provenance-badge {
  cursor: pointer;
}

.provenance-popover {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.provenance-section-title {
  font-weight: 600;
  font-size: 13px;
}

.provenance-item {
  padding: 6px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.provenance-item-name {
  font-weight: 500;
  font-size: 13px;
}

.provenance-unit {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.provenance-item-desc,
.provenance-meta-row {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.provenance-filter-chip {
  margin-right: 6px;
}

.provenance-ont-tag {
  margin-right: 4px;
}

.drill-error {
  margin-bottom: 12px;
}

.drill-pagination {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
</style>
