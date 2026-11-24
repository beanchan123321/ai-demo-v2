<!--AI-GEN:2026-11-05 [FIX] by [Deepseek-V4.1-Flash] ZR - 模块筛选改用统一字典，补齐数据源等缺失模块-->
<!--AI-GEN:2026-11-04 [FIX] by [GLM] CHB - 修复筛选区时间范围换行后与模块等条件粘连-->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination，两行筛选合并为可换行单表单） -->
<template>
  <div class="log-page tm-page">
    <!-- 搜索区：横向弹性换行，窄屏自动折行 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="模块">
          <!--AI-GEN:2026-11-05 [FIX] by [Deepseek-V4.1-Flash] ZR（模块改用统一字典，补齐数据源等缺失项；支持搜索）-->
          <el-select v-model="queryForm.module" clearable filterable placeholder="全部模块" style="width: 180px">
            <el-option v-for="m in LOG_MODULES" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="操作人">
          <el-input v-model="queryForm.operatorName" clearable placeholder="操作人" style="width: 140px" />
        </el-form-item>
        <el-form-item label="异常类型">
          <el-input v-model="queryForm.exceptionType" clearable placeholder="异常类名" style="width: 200px" />
        </el-form-item>
        <el-form-item label="时间范围">
          <!--@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 时间组件全站统一：分隔符显式「至」+ 前缀图标日历（datetimerange 默认时钟，CTL-04）-->
          <el-date-picker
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
        <el-form-item>
          <el-button
            type="primary"
            :icon="Search"
            @click="
              queryForm.pageNum = 1;
              loadData();
            "
            >搜索</el-button>
          <el-button :icon="RefreshLeft" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <el-table :data="tableData" v-loading="loading" class="tm-table">
        <template #empty><el-empty description="暂无异常日志" :image-size="80" /></template>
        <el-table-column prop="module" label="模块" width="130" />
        <el-table-column prop="operation" label="操作" width="160" />
        <el-table-column prop="exceptionType" label="异常类型" min-width="220" show-overflow-tooltip />
        <el-table-column prop="exceptionMessage" label="异常消息" min-width="250" show-overflow-tooltip />
        <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 操作人ID 加宽（100→180）+ 溢出省略：雪花 ID 18 位，原宽度换行-->
        <el-table-column prop="operatorId" label="操作人ID" width="180" align="right" show-overflow-tooltip />
        <el-table-column prop="operatorName" label="操作人" width="110" />
        <el-table-column prop="requestUri" label="请求URI" min-width="200" show-overflow-tooltip />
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
    <el-dialog v-model="detailVisible" title="异常日志详情" width="800px">
      <!--@AI-GEN:2026-11-10 [FIX] by [GLM] CHB 详情表列宽失真修复：加 log-detail-desc 定宽标签+内容断行（样式见底部）-->
      <el-descriptions :column="2" border class="log-detail-desc" v-if="currentRow" v-loading="detailLoading">
        <el-descriptions-item label="模块">{{ currentRow.module }}</el-descriptions-item>
        <el-descriptions-item label="操作">{{ currentRow.operation }}</el-descriptions-item>
        <el-descriptions-item label="描述" :span="2">{{ currentRow.description }}</el-descriptions-item>
        <el-descriptions-item label="请求方法">{{ currentRow.httpMethod }}</el-descriptions-item>
        <el-descriptions-item label="IP">{{ currentRow.ip }}</el-descriptions-item>
        <el-descriptions-item label="请求URI" :span="2">{{ currentRow.requestUri }}</el-descriptions-item>
        <el-descriptions-item label="操作人ID">{{ currentRow.operatorId }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ currentRow.operatorName }}</el-descriptions-item>
        <el-descriptions-item label="时间">{{ formatDateTime(currentRow.createTime) }}</el-descriptions-item>
        <el-descriptions-item label="异常类型" :span="2">
          <span style="color: var(--el-color-warning)">{{ currentRow.exceptionType }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="异常消息" :span="2">
          <span style="color: var(--el-color-danger)">{{ currentRow.exceptionMessage }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="请求参数" :span="2">
          <div style="max-height: 120px; overflow-y: auto; word-break: break-all">{{ currentRow.requestParams }}</div>
        </el-descriptions-item>
      </el-descriptions>
      <div style="margin-top: 16px" v-if="currentRow">
        <div style="font-weight: bold; margin-bottom: 8px">堆栈信息:</div>
        <pre class="stack-trace">{{ currentRow.stackTrace }}</pre>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { Search, RefreshLeft, Calendar } from '@element-plus/icons-vue';
import { LOG_MODULES } from '@/utils/logModules'; //@AI-GEN:2026-11-05 [NEW] by [Deepseek-V4.1-Flash] ZR（统一模块字典）
import { getExceptionLogPage, getExceptionLogDetail } from '@/api/log';

const loading = ref(false);
const tableData = ref([]);
const total = ref(0);
const dateRange = ref(null);
const detailVisible = ref(false);
const detailLoading = ref(false); //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情异步加载态
const currentRow = ref(null);

const queryForm = reactive({
  pageNum: 1,
  pageSize: 10,
  module: '',
  operatorName: '',
  exceptionType: '',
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
    const res = await getExceptionLogPage(params);
    if (res.code === 200) {
      tableData.value = res.data.records || [];
      total.value = Number(res.data.total) || 0;
    }
  } finally {
    loading.value = false;
  }
}

function resetQuery() {
  queryForm.pageNum = 1;
  queryForm.module = '';
  queryForm.operatorName = '';
  queryForm.exceptionType = '';
  queryForm.keyword = '';
  dateRange.value = null;
  loadData();
}

//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 列表行不含 stack_trace 等大字段，详情弹窗改按 id 异步取全列
async function showDetail(row) {
  currentRow.value = row;
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getExceptionLogDetail(row.id);
    if (res.code === 200 && detailVisible.value) {
      currentRow.value = res.data;
    }
  } catch (e) {
    console.error(e);
  } finally {
    detailLoading.value = false;
  }
}

onMounted(() => loadData());
</script>

<style scoped>
/* 页面外壳、卡片、表格、筛选栏、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
/* @AI-GEN:2026-11-10 [FIX] by [GLM] CHB 详情描述表默认 auto 布局被长内容（异常类名/URI/堆栈）撑破：
   标签列被挤成竖排单字、长 token 横向溢出弹窗——改 fixed 布局+标签定宽+单元格可断行 */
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
.stack-trace {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 16px;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.5;
  max-height: 400px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
