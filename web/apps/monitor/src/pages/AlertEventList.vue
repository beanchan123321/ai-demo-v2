<template>
  <div class="alert-event-container tm-page">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="关键字">
          <el-input
            v-model="queryForm.keyword"
            placeholder="规则名称 / 指标名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="类型">
          <el-select v-model="queryForm.alertType" placeholder="全部" clearable style="width: 150px">
            <el-option label="自定义数据集指标" value="DATASET" />
            <el-option label="系统预置告警" value="SYSTEM" />
          </el-select>
        </el-form-item>

        
        <el-form-item label="等级">
          <el-select v-model="queryForm.alertLevel" placeholder="全部" clearable style="width: 120px">
            <el-option label="一般" value="LOW" />
            <el-option label="重要" value="MEDIUM" />
            <el-option label="紧急" value="HIGH" />
          </el-select>
        </el-form-item>

        <el-form-item label="站内状态">
          <el-select v-model="queryForm.siteRead" placeholder="全部" clearable style="width: 120px">
            <el-option label="未读" :value="0" />
            <el-option label="已读" :value="1" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 数据表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <div class="toolbar">
        
        <el-button
          :icon="Delete"
          :disabled="!selectedIds.length"
          :loading="batchDeleting"
          @click="handleBatchDelete"
          v-if="hasPermission('monitor:alert-event:delete')"
        >
          删除（{{ selectedIds.length }}）
        </el-button>
        <el-button
          :icon="Download"
          :loading="exporting"
          :disabled="!!rowAction"
          @click="handleExport"
          v-if="hasPermission('monitor:alert-event:export')"
        >
          导出{{ selectedIds.length ? `（${selectedIds.length} 条）` : '（当前过滤全部）' }}
        </el-button>
      </div>

      <div v-if="loading" class="ai-topbar-progress" />
      <el-table
        :data="eventList"
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
        row-key="id"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="46" />

        <el-table-column prop="ruleName" label="规则名称" min-width="140" show-overflow-tooltip />

        <el-table-column label="类型" width="130" align="center">
          <template #default="{ row }">
            <el-tag :type="row.alertType === 'SYSTEM' ? 'danger' : 'primary'" size="small">
              {{ alertTypeLabel(row.alertType) }}
            </el-tag>
          </template>
        </el-table-column>

        
        <el-table-column label="等级" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="levelTag(row.alertLevel)" size="small">{{ levelLabel(row.alertLevel) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="命中指标" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.metricName || '-' }}</span>
            <el-tag v-if="row.metricField" size="small" type="info" class="metric-tag">{{ row.metricField }}</el-tag>
          </template>
        </el-table-column>

        
        
        <el-table-column label="触发值" width="140" align="center">
          <template #default="{ row }">
            <span class="trigger-value-line">
              <el-tag type="danger" size="small" :title="String(row.triggerValue ?? '-')">{{
                row.triggerValue ?? '-'
              }}</el-tag>
              <span class="threshold-text">{{ row.operator }} {{ row.expectedValue }}</span>
            </span>
          </template>
        </el-table-column>

        <el-table-column label="告警方式" min-width="130">
          <template #default="{ row }">
            <el-tag
              v-for="m in parseMethods(row.alertMethods)"
              :key="m"
              size="small"
              class="metric-tag"
              :type="m === 'EMAIL' ? 'info' : 'warning'"
            >
              {{ methodLabel(m) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="站内状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.siteRead === 1 ? 'info' : 'danger'" size="small">{{
              row.siteRead === 1 ? '已读' : '未读'
            }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="触发时间" width="165">
          <template #default="{ row }">{{ formatTime(row.triggerTime) }}</template>
        </el-table-column>

        <el-table-column label="操作" width="210" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button link :disabled="!!rowAction" @click="handleViewDetail(row)">详情</el-button>
            <el-button v-if="row.siteRead === 0" link :disabled="!!rowAction" @click="handleMarkRead(row)"
              >标记已读</el-button>
            <el-button
              link
              type="danger"
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('monitor:alert-event:delete')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-container tm-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="
            pageNum = 1;
            loadEvents();
          "
          @current-change="loadEvents"
        />
      </div>
    </el-card>

    <!-- 详情弹窗 -->
    <el-drawer v-model="detailVisible" title="告警详情" size="min(92vw, 860px)" class="ai-drawer">
      <el-descriptions v-if="detailData" :column="2" border>
        <el-descriptions-item label="规则名称">{{ detailData.ruleName }}</el-descriptions-item>
        <el-descriptions-item label="类型">
          <el-tag :type="detailData.alertType === 'SYSTEM' ? 'danger' : 'primary'" size="small">{{
            alertTypeLabel(detailData.alertType)
          }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="命中指标"
          >{{ detailData.metricName || '-' }}（{{ detailData.metricField || '-' }}）</el-descriptions-item
        >
        <el-descriptions-item label="触发条件">
          {{ detailData.triggerValue }} {{ detailData.operator }} {{ detailData.expectedValue }}
        </el-descriptions-item>
        <el-descriptions-item label="告警方式" :span="2">
          <el-tag v-for="m in parseMethods(detailData.alertMethods)" :key="m" size="small" class="metric-tag">{{
            methodLabel(m)
          }}</el-tag>
        </el-descriptions-item>
        
        <el-descriptions-item label="告警等级">
          <el-tag :type="levelTag(detailData.alertLevel)" size="small">{{ levelLabel(detailData.alertLevel) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="站内状态">{{ detailData.siteRead === 1 ? '已读' : '未读' }}</el-descriptions-item>
        <el-descriptions-item label="触发时间">{{ formatTime(detailData.triggerTime) }}</el-descriptions-item>
        <el-descriptions-item label="告警内容" :span="2">
          <div class="notification-content">{{ detailData.notificationContent || '-' }}</div>
        </el-descriptions-item>
      </el-descriptions>

      <el-divider content-position="left">关联通知历史</el-divider>
      <el-table :data="detailNotifications" size="small" border v-loading="detailLoading">
        <el-table-column prop="channelName" label="渠道" min-width="110" />
        <el-table-column prop="recipient" label="接收者" min-width="150" show-overflow-tooltip />
        <el-table-column label="发送状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.sendStatus === 'SENT' ? 'success' : row.sendStatus === 'FAILED' ? 'danger' : 'warning'"
              size="small"
            >
              {{ statusLabel(row.sendStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发送时间" width="160">
          <template #default="{ row }">{{ formatTime(row.sentTime || row.createTime) }}</template>
        </el-table-column>
        <el-table-column prop="errorMessage" label="错误信息" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.errorMessage || '-' }}</template>
        </el-table-column>
      </el-table>
      <div v-if="!detailLoading && !detailNotifications.length" class="empty-notifications">
        该告警无关联通知记录（纯站内通知或未配置邮箱渠道）
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError } from '@web/shared/utils/notify';
import { Search, RefreshLeft, Delete, Download } from '@element-plus/icons-vue';
import {
  getAlertEventPage,
  getAlertEventDetail,
  deleteAlertEvent,
  batchDeleteAlertEvents,
  exportAlertEvents,
  markAlertEventRead
} from '@web/shared/src/api/monitor/index.js';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';

const eventList = ref([]);
const loading = ref(false);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);
const selectedIds = ref([]);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮
const rowAction = ref('');
// PRG-08 工具栏批量删除/导出按钮转圈
const batchDeleting = ref(false);
const exporting = ref(false);

const queryForm = reactive({
  keyword: '',
  alertType: null,
  alertLevel: null,
  siteRead: null
});

const detailVisible = ref(false);
const detailData = ref(null);
const detailNotifications = ref([]);
const detailLoading = ref(false);

async function loadEvents() {
  loading.value = true;
  try {
    const res = await getAlertEventPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      ...queryForm
    });
    eventList.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (error) {
    console.warn('[AlertEventList] 告警列表加载失败', error);
    // 列表加载失败仅向用户提示（request 拦截器已输出错误详情），无需中断页面
    notifyError('获取告警列表失败');
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  loadEvents();
}

function handleReset() {
  queryForm.keyword = '';
  queryForm.alertType = null;
  queryForm.alertLevel = null;
  queryForm.siteRead = null;
  handleSearch();
}

function handleSelectionChange(rows) {
  selectedIds.value = rows.map(row => row.id);
}

function alertTypeLabel(type) {
  return type === 'SYSTEM' ? '系统预置告警' : '自定义数据集指标';
}

function levelLabel(level) {
  const map = { LOW: '一般', MEDIUM: '重要', HIGH: '紧急' };
  return map[level] || '-';
}

function levelTag(level) {
  const map = { LOW: 'info', MEDIUM: 'warning', HIGH: 'danger' };
  return map[level] || 'info';
}

function methodLabel(method) {
  const map = { SITE_POPUP: '站内弹窗', SITE_GLOBAL: '全局提示', EMAIL: '邮箱' };
  return map[method] || method;
}

function statusLabel(status) {
  const map = { SENT: '已发送', PENDING: '待发送', FAILED: '失败', RETRY: '重试中' };
  return map[status] || status;
}

function parseMethods(value) {
  if (Array.isArray(value)) return value;
  if (value === null || value === undefined || value === '') return [];
  try {
    const parsed = JSON.parse(value);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function formatTime(time) {
  return formatDateTime(time, '-');
}

async function handleViewDetail(row) {
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getAlertEventDetail(row.id);
    detailData.value = res.data?.event || row;
    detailNotifications.value = res.data?.notifications || [];
  } catch (error) {
    console.warn('[AlertEventList] 告警详情加载失败', error);
    // 详情加载失败仅提示（拦截器已输出错误详情），弹窗保留已回显行数据
    notifyError('获取告警详情失败');
  } finally {
    detailLoading.value = false;
  }
}

async function handleMarkRead(row) {
  try {
    await markAlertEventRead(row.id);
    row.siteRead = 1;
    notifySuccess('已标记为已读');
  } catch (error) {
    console.warn('[AlertEventList] 标记已读失败', error);
    // 标记失败仅提示（拦截器已输出错误详情），行状态保持未读
    notifyError('标记失败');
  }
}

function handleDelete(row) {
  if (!ensurePermission('monitor:alert-event:delete')) return;
  ElMessageBox.confirm(`确定删除告警"${row.ruleName}"（${formatTime(row.triggerTime)}）吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      rowAction.value = 'del:' + row.id;
      try {
        await deleteAlertEvent(row.id);
        notifySuccess('删除成功');
        loadEvents();
      } catch (error) {
        console.warn('[AlertEventList] 告警删除失败', error);
        // 删除失败仅提示（拦截器已输出错误详情），列表保持原状
        notifyError('删除失败');
      } finally {
        rowAction.value = '';
      }
    })
    .catch(err => {
      if (err !== 'cancel' && err !== 'close') console.warn('[AlertEventList] 删除确认流程异常', err);
    });
}

function handleBatchDelete() {
  if (!ensurePermission('monitor:alert-event:delete')) return;
  ElMessageBox.confirm(`确定删除选中的 ${selectedIds.value.length} 条告警记录吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 批量删除按钮转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      batchDeleting.value = true;
      try {
        await batchDeleteAlertEvents(selectedIds.value.map(String));
        notifySuccess('批量删除成功');
        loadEvents();
      } catch (error) {
        console.warn('[AlertEventList] 告警批量删除失败', error);
        // 批量删除失败仅提示（拦截器已输出错误详情），列表保持原状
        notifyError('批量删除失败');
      } finally {
        batchDeleting.value = false;
      }
    })
    .catch(err => {
      if (err !== 'cancel' && err !== 'close') console.warn('[AlertEventList] 批量删除确认流程异常', err);
    });
}

async function handleExport() {
  // PRG-08 导出按钮转圈（导出耗时可达秒级，豁免全局遮罩）
  exporting.value = true;
  try {
    const params = selectedIds.value.length
      ? { ids: selectedIds.value.join(',') }
      : {
          keyword: queryForm.keyword || undefined,
          alertType: queryForm.alertType || undefined,
          alertLevel: queryForm.alertLevel || undefined,
          siteRead: queryForm.siteRead
        };
    const blob = await exportAlertEvents(params);
    const url = window.URL.createObjectURL(
      new Blob([blob], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
    );
    const link = document.createElement('a');
    link.href = url;
    link.download = `告警管理_${new Date().toISOString().slice(0, 10)}.xlsx`;
    link.click();
    window.URL.revokeObjectURL(url);
    notifySuccess('导出成功');
  } catch (error) {
    console.warn('[AlertEventList] 告警导出失败', error);
    // 导出失败仅提示（拦截器已输出错误详情），loading 由 finally 复位
    notifyError('导出失败');
  } finally {
    exporting.value = false;
  }
}

onMounted(() => {
  loadEvents();
});

let _autoFilterTimer = null;
watch(() => [queryForm.keyword, queryForm.alertType, queryForm.alertLevel, queryForm.siteRead], () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => handleSearch(), 300);
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.metric-tag {
  margin-right: 6px;
  margin-bottom: 2px;
}

.trigger-value-line {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  white-space: nowrap;
}

.threshold-text {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.notification-content {
  white-space: pre-wrap;
  line-height: 1.7;
  color: var(--el-text-color-regular);
}

.empty-notifications {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  text-align: center;
  padding: 12px 0;
}
</style>
