<template>
  <div class="log-page tm-page">
    <!-- 搜索区：横向弹性换行，窄屏自动折行 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="时间范围">
          <el-date-picker
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            :prefix-icon="Calendar"
            style="width: 340px"
          />
        </el-form-item>
        <el-form-item label="操作人">
          <el-input v-model="queryForm.operatorName" clearable placeholder="操作人" style="width: 140px" />
        </el-form-item>
        <el-form-item label="风险等级">
          <el-select v-model="queryForm.riskLevel" clearable placeholder="全部等级" style="width: 120px">
            <el-option v-for="item in riskLevelOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="资源类型">
          <el-select v-model="queryForm.resourceType" clearable filterable placeholder="全部资源" style="width: 150px">
            <el-option v-for="rt in resourceTypeOptions" :key="rt" :label="rt" :value="rt" />
          </el-select>
        </el-form-item>
        <el-form-item label="结果状态">
          <el-select v-model="queryForm.status" clearable placeholder="全部" style="width: 100px">
            <el-option label="成功" :value="1" />
            <el-option label="失败" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="TraceId">
          <el-input v-model="queryForm.traceId" clearable placeholder="全链路 TraceId" style="width: 190px" />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <el-table :data="tableData" v-loading="loading" class="tm-table">
        <template #empty><el-empty description="暂无等保安全审计记录" :image-size="80" /></template>
        <el-table-column
          prop="eventTime"
          label="审计时间"
          width="170"
          :formatter="row => formatDateTime(row.eventTime)"
        />
        <el-table-column prop="operatorName" label="操作人" width="120">
          <template #default="{ row }">{{ row.operatorName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="deptName" label="所属部门" width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.deptName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="riskLevel" label="风险等级" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="riskTagType(row.riskLevel)" size="small">{{ riskLabel(row.riskLevel) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="resourceType" label="资源类型" width="140" show-overflow-tooltip />
        <el-table-column prop="resourceId" label="资源标识" width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.resourceId || '-' }}</template>
        </el-table-column>
        <el-table-column prop="module" label="模块" width="120" />
        <el-table-column prop="operation" label="操作" width="140" show-overflow-tooltip />
        <el-table-column prop="status" label="结果" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.status === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="traceId" label="TraceId" min-width="170" show-overflow-tooltip />
        <el-table-column prop="ip" label="IP" width="135" />
        <el-table-column label="操作" width="80" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <el-button link @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="queryForm.pageNum"
          v-model:page-size="queryForm.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="loadData"
          @current-change="loadData"
        />
      </div>
    </el-card>

    <!-- 详情弹窗 -->
    <el-dialog v-model="detailVisible" title="安全审计日志详情（数仓只读）" width="720px">
      <el-descriptions :column="2" border class="log-detail-desc" v-if="currentRow" v-loading="detailLoading">
        <el-descriptions-item label="审计时间">{{ formatDateTime(currentRow.eventTime) }}</el-descriptions-item>
        <el-descriptions-item label="风险等级">
          <el-tag :type="riskTagType(currentRow.riskLevel)" size="small">{{ riskLabel(currentRow.riskLevel) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="操作人">{{ currentRow.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="部门 / 角色">
          {{ currentRow.deptName || '-' }} / {{ currentRow.roleNames || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="资源类型">{{ currentRow.resourceType || '-' }}</el-descriptions-item>
        <el-descriptions-item label="资源标识">{{ currentRow.resourceId || '-' }}</el-descriptions-item>
        <el-descriptions-item label="业务模块">{{ currentRow.module }}</el-descriptions-item>
        <el-descriptions-item label="操作类型">{{ currentRow.operation }}</el-descriptions-item>
        <el-descriptions-item label="结果状态">
          <el-tag :type="currentRow.status === 1 ? 'success' : 'danger'" size="small">
            {{ currentRow.status === 1 ? '成功' : '失败' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="耗时">{{ currentRow.executionTime }} ms</el-descriptions-item>
        <el-descriptions-item label="TraceId" :span="2">{{ currentRow.traceId || '-' }}</el-descriptions-item>
        <el-descriptions-item label="请求URI" :span="2">
          {{ currentRow.httpMethod }} {{ currentRow.requestUri }}
        </el-descriptions-item>
        <el-descriptions-item label="变更前快照" :span="2" v-if="currentRow.beforeValue">
          <div class="snapshot-box">{{ currentRow.beforeValue }}</div>
        </el-descriptions-item>
        <el-descriptions-item label="变更后快照" :span="2" v-if="currentRow.afterValue">
          <div class="snapshot-box">{{ currentRow.afterValue }}</div>
        </el-descriptions-item>
        <el-descriptions-item label="请求参数" :span="2" v-if="currentRow.requestParams">
          <div class="snapshot-box">{{ currentRow.requestParams }}</div>
        </el-descriptions-item>
        <el-descriptions-item label="错误信息" :span="2" v-if="currentRow.errorMsg">
          <span style="color: var(--el-color-danger)">{{ currentRow.errorMsg }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Search, RefreshLeft, Calendar } from '@element-plus/icons-vue';
import {
  getSecurityAuditLogPage,
  getSecurityAuditLogDetail,
  getSecurityAuditLogMeta
} from '@web/shared/src/api/log';

const loading = ref(false);
const tableData = ref([]);
const total = ref(0);
const dateRange = ref(null);
const detailVisible = ref(false);
const detailLoading = ref(false);
const currentRow = ref(null);

const riskLevelOptions = ref([
  { value: 'HIGH', label: '高危' },
  { value: 'MEDIUM', label: '中风险' },
  { value: 'LOW', label: '低风险' }
]);

const resourceTypeOptions = ref([
  'SYS_USER',
  'SYS_ROLE',
  'SYS_ROLE_GROUP',
  'SYS_PERMISSION',
  'SYS_MENU',
  'SYS_DEPT',
  'SYS_CONFIG',
  'SYS_AUTH'
]);

const queryForm = reactive({
  pageNum: 1,
  pageSize: 20,
  operatorName: '',
  riskLevel: '',
  resourceType: '',
  status: null,
  traceId: '',
  startTime: '',
  endTime: ''
});

function riskTagType(level) {
  if (level === 'HIGH') return 'danger';
  if (level === 'MEDIUM') return 'warning';
  return 'info';
}

function riskLabel(level) {
  if (level === 'HIGH') return '高危';
  if (level === 'MEDIUM') return '中风险';
  return '低风险';
}

async function loadMeta() {
  try {
    const res = await getSecurityAuditLogMeta();
    if (res.code === 200 && res.data) {
      if (Array.isArray(res.data.riskLevels) && res.data.riskLevels.length > 0) {
        riskLevelOptions.value = res.data.riskLevels;
      }
      if (Array.isArray(res.data.resourceTypes) && res.data.resourceTypes.length > 0) {
        resourceTypeOptions.value = res.data.resourceTypes;
      }
    }
  } catch (e) {
    console.warn('[SecurityAuditLog] 加载元数据失败，使用默认枚举:', e);
  }
}

async function loadData() {
  loading.value = true;
  try {
    const payload = { ...queryForm };
    if (dateRange.value && dateRange.value.length === 2) {
      payload.startTime = dateRange.value[0];
      payload.endTime = dateRange.value[1];
    } else {
      payload.startTime = '';
      payload.endTime = '';
    }
    const res = await getSecurityAuditLogPage(payload);
    if (res.code === 200 && res.data) {
      tableData.value = res.data.records || [];
      total.value = Number(res.data.total) || 0;
    }
  } catch (e) {
    console.error('[SecurityAuditLog] 数仓审计日志查询失败:', e);
  } finally {
    loading.value = false;
  }
}

let filterTimer = null;
watch(
  () => [
    queryForm.operatorName,
    queryForm.riskLevel,
    queryForm.resourceType,
    queryForm.status,
    queryForm.traceId,
    dateRange.value
  ],
  () => {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(() => {
      queryForm.pageNum = 1;
      loadData();
    }, 300);
  }
);

onBeforeUnmount(() => {
  clearTimeout(filterTimer);
});

async function showDetail(row) {
  currentRow.value = row;
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getSecurityAuditLogDetail(row.id);
    if (res.code === 200 && res.data && detailVisible.value) {
      currentRow.value = res.data;
    }
  } catch (e) {
    console.error('[SecurityAuditLog] 获取审计详情失败:', e);
  } finally {
    detailLoading.value = false;
  }
}

onMounted(() => {
  loadMeta();
  loadData();
});
</script>

<style scoped>
.log-detail-desc :deep(.el-descriptions__table) {
  table-layout: fixed;
  width: 100%;
}

.log-detail-desc :deep(.el-descriptions__label) {
  width: 110px;
}

.log-detail-desc :deep(.el-descriptions__cell) {
  word-break: break-all;
  overflow-wrap: anywhere;
}

.snapshot-box {
  max-height: 180px;
  overflow-y: auto;
  word-break: break-all;
  font-family: monospace;
  font-size: 12px;
}
</style>
