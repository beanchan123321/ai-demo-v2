<template>
  <div class="log-page tm-page">
    <!-- 搜索区：横向弹性换行，窄屏自动折行 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="模块">
          
          <el-select v-model="queryForm.module" clearable filterable placeholder="全部模块" style="width: 180px">
            <el-option v-for="m in LOG_MODULES" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="操作人">
          <el-input v-model="queryForm.operatorName" clearable placeholder="操作人" style="width: 140px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="queryForm.status" clearable placeholder="全部" style="width: 100px">
            <el-option label="成功" :value="1" />
            <el-option label="失败" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="时间范围">
          
          <AiDateRangeInput
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            :prefix-icon="Calendar"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="queryForm.keyword" clearable placeholder="操作/描述/URI" style="width: 240px" />
        </el-form-item>
        <el-form-item v-if="hasPermission('log:operation:export')">
          <el-button :icon="Download" :loading="exporting" @click="handleExport">导出</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card ai-card-tech">
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="tableData"
        :loading="loading"
        empty-text="暂无操作日志"
        :title-prop="row => row.operation || row.module || '-'"
        :status-prop="row => ({ label: row.status === 1 ? '成功' : '失败', type: row.status === 1 ? 'success' : 'danger' })"
        :fields="[
          { label: '模块', prop: 'module' },
          { label: '操作人', prop: 'operatorName' },
          { label: '耗时(ms)', prop: 'executionTime' },
          { label: '时间', formatter: row => formatDateTime(row.createTime) }
        ]"
        :row-actions="row => [{ key: 'detail', label: '详情', handler: () => showDetail(row) }]"
        :page-num="queryForm.pageNum"
        :page-size="queryForm.pageSize"
        :total="total"
        @update:page-num="val => { queryForm.pageNum = val; loadData(); }"
      />
      <el-table v-else :data="tableData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <template #empty><AiEmptyState compact description="暂无操作日志" /></template>
        <el-table-column prop="module" label="模块" width="130" />
        <el-table-column prop="operation" label="操作" width="160" />
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip />
        <el-table-column prop="httpMethod" label="方法" width="80" />
        <el-table-column prop="requestUri" label="请求URI" min-width="200" show-overflow-tooltip />
        
        <el-table-column prop="operatorId" label="操作人ID" width="180" align="right" show-overflow-tooltip />
        <el-table-column prop="operatorName" label="操作人" width="110" />
        <el-table-column prop="executionTime" label="耗时(ms)" width="100" align="right" />
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.status === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="140" />
        <el-table-column
          prop="createTime"
          label="时间"
          width="170"
          :formatter="row => formatDateTime(row.createTime)"
        />
        <el-table-column label="操作" width="80" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <el-button link @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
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
    <el-drawer v-model="detailVisible" title="操作日志详情" size="min(92vw, 650px)" class="ai-drawer">
      
      <el-descriptions :column="2" border class="log-detail-desc" v-if="currentRow" v-loading="detailLoading">
        <el-descriptions-item label="模块">{{ currentRow.module }}</el-descriptions-item>
        <el-descriptions-item label="操作">{{ currentRow.operation }}</el-descriptions-item>
        <el-descriptions-item label="描述" :span="2">{{ currentRow.description }}</el-descriptions-item>
        <el-descriptions-item label="请求方法">{{ currentRow.httpMethod }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="currentRow.status === 1 ? 'success' : 'danger'" size="small">
            {{ currentRow.status === 1 ? '成功' : '失败' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="请求URI" :span="2">{{ currentRow.requestUri }}</el-descriptions-item>
        <el-descriptions-item label="操作人ID">{{ currentRow.operatorId }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ currentRow.operatorName }}</el-descriptions-item>
        <el-descriptions-item label="IP">{{ currentRow.ip }}</el-descriptions-item>
        <el-descriptions-item label="耗时">{{ currentRow.executionTime }} ms</el-descriptions-item>
        <el-descriptions-item label="时间">{{ formatDateTime(currentRow.createTime) }}</el-descriptions-item>
        <el-descriptions-item label="请求参数" :span="2">
          <div style="max-height: 200px; overflow-y: auto; word-break: break-all">{{ currentRow.requestParams }}</div>
        </el-descriptions-item>
        <el-descriptions-item label="错误信息" :span="2" v-if="currentRow.errorMsg">
          <span style="color: var(--el-color-danger)">{{ currentRow.errorMsg }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, watch } from 'vue';
import { notifySuccess } from '@web/shared/utils/notify';
import { Download, Calendar } from '@element-plus/icons-vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import { AiDateRangeInput, AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import { hasPermission } from '@web/shared/src/utils/permission';
import { LOG_MODULES } from '../utils/logModules';
import { getOperationLogPage, getOperationLogDetail, exportOperationLogs } from '@web/shared/src/api/log';

const loading = ref(false);
const exporting = ref(false);
const tableData = ref([]);
const total = ref(0);
const dateRange = ref(null);
const detailVisible = ref(false);
const detailLoading = ref(false);
const currentRow = ref(null);

const queryForm = reactive({
  pageNum: 1,
  pageSize: 10,
  module: '',
  operatorName: '',
  status: null,
  keyword: '',
  startTime: '',
  endTime: ''
});

async function loadData() {
  loading.value = true;
  try {
    const params = { ...queryForm };
    if (dateRange.value && dateRange.value.length === 2) {
      params.startTime = dateRange.value[0];
      params.endTime = dateRange.value[1];
    } else {
      params.startTime = '';
      params.endTime = '';
    }
    const res = await getOperationLogPage(params);
    if (res.code === 200) {
      tableData.value = res.data.records || [];
      total.value = Number(res.data.total) || 0;
    }
  } finally {
    loading.value = false;
  }
}

async function handleExport() {
  exporting.value = true;
  try {
    const params = { ...queryForm };
    delete params.pageNum;
    delete params.pageSize;
    if (dateRange.value && dateRange.value.length === 2) {
      params.startTime = dateRange.value[0];
      params.endTime = dateRange.value[1];
    } else {
      params.startTime = '';
      params.endTime = '';
    }
    const res = await exportOperationLogs(params);
    const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `操作日志_${formatDateTime(new Date()).replace(/[- :]/g, '')}.xlsx`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
    notifySuccess('导出成功');
  } catch (e) {
    console.error(e);
  } finally {
    exporting.value = false;
  }
}

async function showDetail(row) {
  currentRow.value = row;
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getOperationLogDetail(row.id);
    if (res.code === 200 && detailVisible.value) {
      currentRow.value = res.data;
    }
  } catch (e) {
    console.error(e);
  } finally {
    detailLoading.value = false;
  }
}

let _filterTimer = null;
watch([() => JSON.stringify({ ...queryForm, pageNum: 0, pageSize: 0 }), dateRange], () => {
  if (_filterTimer) clearTimeout(_filterTimer);
  _filterTimer = setTimeout(() => { queryForm.pageNum = 1; loadData(); }, 300);
});

onMounted(() => loadData());
</script>

<style scoped>
/* 页面外壳、卡片、表格、筛选栏、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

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
</style>
