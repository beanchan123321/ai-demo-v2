<template>
  <div class="history-container tm-page">
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="规则名称">
          <el-input v-model="queryForm.ruleName" placeholder="请输入规则名称" clearable />
        </el-form-item>

        <el-form-item label="通知渠道">
          
          <el-select v-model="queryForm.channelType" placeholder="全部" clearable style="width: 120px">
            <el-option label="钉钉机器人" value="DINGTALK" />
            <el-option label="企业微信" value="WECHAT" />
            <el-option label="阿里云 SMS" value="SMS" />
            <el-option label="邮箱推送" value="EMAIL" />
          </el-select>
        </el-form-item>

        <el-form-item label="发送状态">
          
          <el-select v-model="queryForm.sendStatus" placeholder="全部" clearable style="width: 96px">
            <el-option label="已发送" value="SENT" />
            <el-option label="待发送" value="PENDING" />
            <el-option label="失败" value="FAILED" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="table-card tm-card ai-card-tech">
      <div v-if="loading" class="ai-topbar-progress" />
      <el-table :data="historyList" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <el-table-column prop="id" label="ID" width="190" />

        <el-table-column prop="ruleName" label="规则名称" min-width="150" />

        
        <el-table-column label="触发值" min-width="120">
          <template #default="{ row }">
            <el-tag :type="row.sendStatus === 'FAILED' ? 'danger' : 'warning'" size="small">{{
              row.triggerValue || '-'
            }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="阈值" width="120">
          <template #default="{ row }">
            <el-tag type="info">{{ row.expectedValue || '-' }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="通知渠道" width="120">
          <template #default="{ row }">
            <el-tag :type="getTypeTag(row.channelType)" size="small">{{ getTypeLabel(row.channelType) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="通知内容" min-width="280" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="notification-preview">{{ row.notificationContent || '暂无通知内容' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="发送状态" width="150">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.sendStatus)">{{ getStatusLabel(row.sendStatus) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="触发时间" width="180">
          <template #default="{ row }">
            {{ formatTime(row.triggerTime || row.createTime) }}
          </template>
        </el-table-column>

        <el-table-column label="操作" width="80" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <el-button link @click="handleViewDetail(row)">详情</el-button>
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
            loadHistory();
          "
          @current-change="loadHistory"
        />
      </div>
    </el-card>

    <!-- 详情弹窗 -->
    <el-drawer v-model="detailVisible" title="告警详情" size="min(92vw, 800px)" class="ai-drawer">
      <el-descriptions v-if="currentDetail" :column="2" border>
        <el-descriptions-item label="规则 ID">{{ currentDetail.ruleId }}</el-descriptions-item>
        <el-descriptions-item label="规则名称">{{ currentDetail.ruleName }}</el-descriptions-item>
        
        <el-descriptions-item label="触发值">
          <el-tag type="warning">{{ currentDetail.triggerValue || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="阈值">
          <el-tag type="info">{{ currentDetail.expectedValue || '-' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="通知渠道">
          <el-tag :type="getTypeTag(currentDetail.channelType)">{{ getTypeLabel(currentDetail.channelType) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="发送状态">
          <el-tag :type="getStatusTag(currentDetail.sendStatus)">{{ getStatusLabel(currentDetail.sendStatus) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="触发时间">{{ formatTime(currentDetail.triggerTime) }}</el-descriptions-item>
        <el-descriptions-item label="发送时间">{{ formatTime(currentDetail.sentTime) }}</el-descriptions-item>
        <el-descriptions-item label="告警详情" :span="2">
          <div class="notification-content">{{ currentDetail.notificationContent || '暂无告警详情' }}</div>
        </el-descriptions-item>
        <el-descriptions-item
          label="错误信息"
          :span="2"
          v-if="currentDetail.errorMessage && currentDetail.sendStatus === 'FAILED'"
        >
          {{ currentDetail.errorMessage }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Search, RefreshLeft } from '@element-plus/icons-vue';
import { useRoute } from 'vue-router';
import { notifyError } from '@web/shared/utils/notify';
import { getHistoryPage } from '@web/shared/src/api/monitor/index.js';

const route = useRoute();
const historyList = ref([]);
const loading = ref(false);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);

const queryForm = reactive({
  ruleName: route.query.ruleName || '',
  // 下拉空值用 null（CTL-07）：'' 会让 el-select 显示空白而非「全部」placeholder，且空串会作为参数上送
  channelType: null,
  sendStatus: null
});

const detailVisible = ref(false);
const currentDetail = ref(null);

async function loadHistory() {
  loading.value = true;
  try {
    const res = await getHistoryPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      ...queryForm
    });
    historyList.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (error) {
    console.warn('[HistoryList] 历史记录加载失败', error);
    // 历史记录加载失败仅提示（拦截器已输出错误详情），无需中断页面
    notifyError('获取历史记录失败');
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  loadHistory();
}

function handleReset() {
  queryForm.ruleName = '';
  queryForm.channelType = null;
  queryForm.sendStatus = null;
  handleSearch();
}

function handleViewDetail(row) {
  currentDetail.value = row;
  detailVisible.value = true;
}

function formatTime(time) {
  return formatDateTime(time, '-');
}

function getTypeTag(type) {
  const map = { DINGTALK: 'warning', WECHAT: 'success', SMS: 'primary', EMAIL: 'info' };
  return map[type] || 'info';
}

function getTypeLabel(type) {
  const map = { DINGTALK: '钉钉机器人', WECHAT: '企业微信', SMS: '阿里云 SMS', EMAIL: '邮箱推送' };
  return map[type] || type;
}

function getStatusTag(status) {
  const map = { SENT: 'success', PENDING: 'warning', FAILED: 'danger' };
  return map[status] || 'info';
}

function getStatusLabel(status) {
  const map = { SENT: '已发送', PENDING: '待发送', FAILED: '失败' };
  return map[status] || status;
}

onMounted(() => {
  loadHistory();
});

let _autoFilterTimer = null;
watch(() => [queryForm.ruleName, queryForm.channelType, queryForm.sendStatus], () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => handleSearch(), 300);
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.notification-preview {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-regular);
}

.notification-content {
  white-space: pre-wrap;
  line-height: 1.7;
  color: var(--el-text-color-regular);
}
</style>
