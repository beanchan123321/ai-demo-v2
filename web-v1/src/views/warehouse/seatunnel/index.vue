<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：重启按钮 loading/禁用改按 jobId 集合（Set），并发重启多行互不覆盖-->
<!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB 状态/类型列枚举值中文显示（FMT-07：jobStatusLabel/jobTypeLabel 映射，未知回退原文）-->
<!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB CANCELED 终态行不渲染停止/重启按钮（白名单 isRestartable/isStoppable，恢复走同步任务页）-->
<!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB 重启完成反馈真实性（UXP-11）：回传新作业号+即时状态分级提示（RUNNING=完成/启动中=等待/UNKNOWN=未确认），新作业行高亮 30s，确认弹窗预告旧行变已取消-->
<!--AI-GEN:2026-11-17 [FIX] by [GLM] CHB 质量流水线 lint 修复：移除未使用的 Refresh 图标导入-->
<!--AI-GEN:2026-11-17 [MOD] by [GLM] CHB 重启落地：POST /warehouse/seatunnel/jobs/restart（反查归属同步任务重启，CDC 任务重新全量快照）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB SeaTunnel 任务停止/重启补 ensurePermission 守卫（无权限不执行）-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-14 [MOD] by [GLM] CHB-->
<!-- @AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination/操作列绿红链接） -->
<template>
  <div class="seatunnel-container tm-page">
    <!-- CDC 同步概览 -->
    <el-card class="cdc-summary tm-card" shadow="never">
      <div class="summary-header">
        <span class="summary-title">CDC 同步概览</span>
        <el-tag type="success" size="small" effect="plain">SeaTunnel CDC</el-tag>
      </div>
      <el-row :gutter="20" class="summary-row">
        <el-col :span="6">
          <div class="stat-item">
            <div class="stat-value">{{ cdcStats.total }}</div>
            <div class="stat-label">CDC 任务总数</div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="stat-item">
            <div class="stat-value" style="color: var(--el-color-success)">{{ cdcStats.running }}</div>
            <div class="stat-label">运行中</div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="stat-item">
            <div class="stat-value" style="color: var(--el-color-danger)">{{ cdcStats.error }}</div>
            <div class="stat-label">异常</div>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="stat-item">
            <div class="stat-value" style="color: #909399">{{ cdcStats.stopped }}</div>
            <div class="stat-label">已停止</div>
          </div>
        </el-col>
      </el-row>
      <div class="summary-note">
        <el-icon><InfoFilled /></el-icon>
        当前 MySQL-CDC 基于 binlog 实时采集数据变更：首次启动执行快照，随后持续增量同步。 CDC 作业由 SeaTunnel
        管理并通过 checkpoint 保证同步进度；下方列表展示已提交的 SeaTunnel 作业（包含 CDC 作业）。
      </div>
    </el-card>

    <!-- 搜索栏 -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form @submit.prevent :model="searchForm" inline class="filter-bar filter-bar--form">
        <el-form-item label="关键词">
          <el-input
            v-model="searchForm.keyword"
            placeholder="搜索任务名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select filterable v-model="searchForm.status" placeholder="全部状态" clearable style="width: 120px">
            <el-option label="运行中" value="RUNNING" />
            <el-option label="已完成" value="FINISHED" />
            <el-option label="失败" value="FAILED" />
            <el-option label="已取消" value="CANCELED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">
            <el-icon><Search /></el-icon>搜索
          </el-button>
          <el-button @click="handleReset">
            <el-icon><RefreshLeft /></el-icon>重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <el-table :data="tableData" v-loading="loading" class="tm-table" :row-class-name="jobRowClassName">
        <template #empty><el-empty description="暂无 SeaTunnel 任务" :image-size="80" /></template>
        <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB Job ID 加宽（140→210）+ 溢出省略：SeaTunnel 作业 ID 较长，原宽度换行-->
        <el-table-column prop="jobId" label="Job ID" width="210" show-overflow-tooltip />
        <el-table-column prop="jobName" label="任务名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="type" label="类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small">{{ jobTypeLabel(row.jobType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ jobStatusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="readRowCount" label="读取行数" width="120" align="right" />
        <el-table-column prop="writeRowCount" label="写入行数" width="120" align="right" />
        <el-table-column
          prop="startTime"
          label="启动时间"
          width="170"
          :formatter="row => formatDateTime(row.startTime)"
        />
        <el-table-column label="操作" width="180" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            <!-- 终态/不可执行状态不渲染按钮（UXP-09/11：灰置误导，CANCELED 是历史行，恢复走同步任务页） //@AI-GEN:2026-11-19 [MOD] by [GLM] CHB -->
            <el-button
              v-if="hasPermission('warehouse:seatunnel:manage') && isStoppable(row.status)"
              link
              @click="handleStop(row)"
              :loading="stopLoading === row.jobId"
              :disabled="restartingJobs.has(row.jobId)"
              >停止</el-button>
            <el-button
              v-if="hasPermission('warehouse:seatunnel:manage') && isRestartable(row.status)"
              link
              @click="handleRestart(row)"
              :loading="restartingJobs.has(row.jobId)"
              :disabled="restartingJobs.has(row.jobId)"
              >重启</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="pageParams.pageNum"
          v-model:page-size="pageParams.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="Number(total) || 0"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue';
import { Search, RefreshLeft, InfoFilled } from '@element-plus/icons-vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getSeaTunnelJobs, stopSeaTunnelJob, restartSeaTunnelJob, getSyncTaskPage } from '@/api/warehouse';
import { buildRestartMessage, RESTART_MESSAGE_DURATION, isRestartable, isStoppable } from './restartFeedback';
import { jobStatusLabel, jobTypeLabel } from './jobStatusText';
import { formatDateTime } from '@/utils/formatDate';
import { hasPermission, ensurePermission } from '@/utils/permission';

const searchForm = reactive({ keyword: '', status: undefined });
const pageParams = reactive({ pageNum: 1, pageSize: 10 });
const total = ref(0);
const tableData = ref([]);
const loading = ref(false);

const cdcStats = reactive({ total: 0, running: 0, error: 0, stopped: 0 });

async function fetchCdcStats() {
  try {
    const res = await getSyncTaskPage({ pageNum: 1, pageSize: 200 });
    const records = res.data?.records || [];
    cdcStats.total = records.length;
    cdcStats.running = records.filter(r => r.status === 'running').length;
    cdcStats.error = records.filter(r => r.status === 'error').length;
    cdcStats.stopped = records.filter(r => r.status === 'stopped').length;
  } catch (e) {
    console.error('CDC stats fetch error:', e);
  }
}

function statusTagType(status) {
  return { RUNNING: 'success', FINISHED: '', FAILED: 'danger', CANCELED: 'warning' }[status] || 'info';
}

async function fetchData() {
  loading.value = true;
  try {
    const res = await getSeaTunnelJobs({
      pageNum: pageParams.pageNum,
      pageSize: pageParams.pageSize,
      keyword: searchForm.keyword || undefined,
      status: searchForm.status || undefined
    });
    tableData.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageParams.pageNum = 1;
  fetchData();
}
function handleReset() {
  searchForm.keyword = '';
  searchForm.status = undefined;
  pageParams.pageNum = 1;
  fetchData();
}
function handleCurrentChange(v) {
  pageParams.pageNum = v;
  fetchData();
}
function handleSizeChange(v) {
  pageParams.pageSize = v;
  pageParams.pageNum = 1;
  fetchData();
}

// PRG-08 停止按钮自带行级转圈（引擎停止确认有反查时延，耗时可达数十秒），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
const stopLoading = ref('');

async function handleStop(row) {
  if (!ensurePermission('warehouse:seatunnel:manage')) return;
  ElMessageBox.confirm(`确定停止任务「${row.jobName}」？`, '提示', { type: 'warning' })
    .then(async () => {
      stopLoading.value = row.jobId;
      try {
        await stopSeaTunnelJob(row.jobId);
        ElMessage.success('任务已停止');
        fetchData();
      } catch (e) {
        console.error(e);
      } finally {
        stopLoading.value = '';
      }
    })
    .catch(() => {});
}

// 重启作业：后端反查归属同步任务后走完整重启链路（停止当前作业→重新提交）。
// CDC 任务重启会重新执行全量快照、清空 Doris 目标表重灌，确认弹窗必须显式告知；
// 重启耗时可达数十秒（停止等待终态 + 重新提交），按钮带 loading 防重复点击。
// 用 Set 记录所有在途 jobId：单个 ref 只保留最后一次点击，并发重启多行时旧行按钮会失去 loading/禁用（OCR medium）
const restartingJobs = ref(new Set());

// 重启完成后高亮新作业行（列表按创建时间倒序，新作业在最上方），避免用户把旧行的
// 「已取消」误读为失败（UXP-11 完成反馈真实性）；30s 后自动清除 //@AI-GEN:2026-11-19 [NEW] by [GLM] CHB
const highlightJobId = ref('');
let highlightTimer = null;

function jobRowClassName({ row }) {
  return row.jobId && row.jobId === highlightJobId.value ? 'seatunnel-job-highlight-row' : '';
}

function markHighlight(jobId) {
  highlightJobId.value = jobId;
  if (highlightTimer) clearTimeout(highlightTimer);
  highlightTimer = setTimeout(() => {
    highlightJobId.value = '';
    highlightTimer = null;
  }, 30000);
}

// 完成反馈按后端回传的真实状态分级（UXP-11），分级逻辑在 ./restartFeedback（可单测）
async function handleRestart(row) {
  if (!ensurePermission('warehouse:seatunnel:manage')) return;
  const cdcHint = row.jobType === 'cdc_sync' ? '（CDC 任务将重新执行全量快照并重灌目标表）' : '';
  ElMessageBox.confirm(
    `确定重启任务「${row.jobName}」？将停止当前作业并重新提交${cdcHint}，耗时可能较长。重启后原作业行显示为「已取消」，新作业以新 Job ID 另起一行并高亮。`,
    '提示',
    { type: 'warning' }
  )
    .then(async () => {
      restartingJobs.value.add(row.jobId);
      try {
        const res = await restartSeaTunnelJob(row.jobId);
        const msg = buildRestartMessage(res?.data);
        // 新作业行在第一页顶部（create_time 倒序），回第一页保证高亮行可见
        pageParams.pageNum = 1;
        markHighlight(res?.data?.newJobId);
        if (msg.type === 'success') {
          ElMessage.success({ message: msg.text, duration: RESTART_MESSAGE_DURATION });
        } else {
          ElMessage.warning({ message: msg.text, duration: RESTART_MESSAGE_DURATION });
        }
        fetchData();
        fetchCdcStats();
      } catch (e) {
        console.error(e);
      } finally {
        restartingJobs.value.delete(row.jobId);
      }
    })
    .catch(() => {});
}

onMounted(() => {
  fetchData();
  fetchCdcStats();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
/* 重启新作业行高亮：EP 主题令牌取色，随皮肤/暗色自适应（禁裸 hex，皮肤色值门禁） //@AI-GEN:2026-11-19 [NEW] by [GLM] CHB */
:deep(.el-table .seatunnel-job-highlight-row td.el-table__cell) {
  background: var(--el-color-primary-light-9);
}
.summary-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}
.summary-title {
  font-size: 16px;
  font-weight: 600;
}
.summary-row {
  margin-bottom: 12px;
}
.stat-item {
  text-align: center;
}
.stat-value {
  font-size: 28px;
  font-weight: 700;
  line-height: 1.2;
}
.stat-label {
  font-size: 13px;
  color: #909399;
  margin-top: 4px;
}
.summary-note {
  font-size: 12px;
  color: #909399;
  display: flex;
  align-items: flex-start;
  gap: 4px;
  line-height: 1.6;
  border-top: 1px solid #f0f0f0;
  padding-top: 12px;
}
</style>
