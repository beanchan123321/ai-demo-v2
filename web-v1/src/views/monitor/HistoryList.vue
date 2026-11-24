<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S2486 忽略异常补注释；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）-->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination/操作列绿红链接） -->
<template>
  <div class="history-container tm-page">
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="规则名称">
          <el-input v-model="queryForm.ruleName" placeholder="请输入规则名称" clearable />
        </el-form-item>

        <el-form-item label="通知渠道">
          <!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB CTL-08 宽度按内容适配：最长选项「钉钉机器人」5字 → 5×14+44≈120px（体系 min-width:96 仅防塌缩）-->
          <el-select v-model="queryForm.channelType" placeholder="全部" clearable style="width: 120px">
            <el-option label="钉钉机器人" value="DINGTALK" />
            <el-option label="企业微信" value="WECHAT" />
            <el-option label="阿里云 SMS" value="SMS" />
            <el-option label="邮箱推送" value="EMAIL" />
          </el-select>
        </el-form-item>

        <el-form-item label="发送状态">
          <!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB 最长选项「已发送/待发送」3字 → 3×14+44≈86 → 96px-->
          <el-select v-model="queryForm.sendStatus" placeholder="全部" clearable style="width: 96px">
            <el-option label="已发送" value="SENT" />
            <el-option label="待发送" value="PENDING" />
            <el-option label="失败" value="FAILED" />
          </el-select>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="table-card tm-card">
      <el-table :data="historyList" v-loading="loading" class="tm-table">
        <el-table-column prop="id" label="ID" width="190" />

        <el-table-column prop="ruleName" label="规则名称" min-width="150" />

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（修复：原引用 metricField/operator 字段实体中不存在，触发指标列恒显示兜底值）-->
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

        <el-table-column label="操作" width="200" fixed="right" class-name="tm-op-cell">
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
    <el-dialog v-model="detailVisible" title="告警详情" width="800px">
      <el-descriptions v-if="currentDetail" :column="2" border>
        <el-descriptions-item label="规则 ID">{{ currentDetail.ruleId }}</el-descriptions-item>
        <el-descriptions-item label="规则名称">{{ currentDetail.ruleName }}</el-descriptions-item>
        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（修复：移除实体中不存在的 metricField/operator 展示项）-->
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
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { Search, RefreshLeft } from '@element-plus/icons-vue';
import { useRoute } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getHistoryPage } from '@/api/monitor/index.js';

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
    ElMessage.error('获取历史记录失败');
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
