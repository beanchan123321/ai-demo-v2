<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S2486 补注释、S7781 replaceAll；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）-->
<!-- //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 来源列英文服务码（terminal-monitoring/VIDEO_DETECTION/monitor-service）转中文显示 -->
<template>
  <div class="sys-message-container tm-page">
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="状态">
          <el-select v-model="queryForm.readFlag" placeholder="全部" clearable style="width: 130px">
            <el-option label="未读" :value="0" />
            <el-option label="已读" :value="1" />
          </el-select>
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="queryForm.msgType" placeholder="全部" clearable style="width: 130px">
            <el-option label="监控告警" value="ALARM" />
            <el-option label="通知" value="NOTICE" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
          <el-button :icon="Finished" @click="handleMarkAllRead" :disabled="unreadCount === 0">全部已读</el-button>
          <!-- 危险操作与列表页视觉基线保持一致：danger + plain + 图标，无数据/无勾选时禁用 -->
          <el-button
            v-if="hasPermission('sys-message:clear')"
            type="danger"
            plain
            :icon="Brush"
            :loading="clearing"
            :disabled="!messageList.length || clearing"
            @click="handleClearAll"
            >{{ clearing ? '清空中…' : '清空消息' }}</el-button>
          <el-button
            v-if="hasPermission('sys-message:delete')"
            type="danger"
            plain
            :icon="Delete"
            :disabled="!selection.length || clearing"
            @click="handleBatchDelete"
          >
            删除{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="tm-card">
      <el-table
        ref="tableRef"
        :data="messageList"
        class="tm-table"
        v-loading="loading"
        row-key="id"
        @row-click="handleRowClick"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="46" align="center" />
        <el-table-column label="" width="60" align="center">
          <template #default="{ row }">
            <el-badge :is-dot="row.readFlag === 0" class="message-dot" />
          </template>
        </el-table-column>

        <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'unread-title': row.readFlag === 0 }">{{ row.title }}</span>
          </template>
        </el-table-column>

        <el-table-column label="类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.msgType === 'ALARM' ? 'danger' : 'info'" size="small">
              {{ row.msgType === 'ALARM' ? '监控告警' : '通知' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="级别" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="levelTag(row.level)" size="small">{{ levelLabel(row.level) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="来源" width="140">
          <template #default="{ row }">{{ messageSourceLabel(row.source) }}</template>
        </el-table-column>

        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>

        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.readFlag === 1 ? 'success' : 'warning'" size="small">
              {{ row.readFlag === 1 ? '已读' : '未读' }}
            </el-tag>
          </template>
        </el-table-column>

        <!-- 行内操作与列表页基线一致：查看=主色文字按钮，删除=danger 文字按钮；@click.stop 避免触发行点击打开详情 -->
        <el-table-column label="操作" width="150" align="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <el-button link @click.stop="handleView(row)">查看</el-button>
            <el-button
              v-if="hasPermission('sys-message:delete')"
              link
              type="danger"
              @click.stop="handleRowDelete(row)"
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
            loadMessages();
          "
          @current-change="loadMessages"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" :title="detailData?.title || '消息详情'" width="640px">
      <el-descriptions v-if="detailData" :column="2" border>
        <el-descriptions-item label="类型">
          <el-tag :type="detailData.msgType === 'ALARM' ? 'danger' : 'info'" size="small">
            {{ detailData.msgType === 'ALARM' ? '监控告警' : '通知' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="级别">
          <el-tag :type="levelTag(detailData.level)" size="small">{{ levelLabel(detailData.level) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="来源">{{ messageSourceLabel(detailData.source) }}</el-descriptions-item>
        <el-descriptions-item label="时间">{{ formatTime(detailData.createTime) }}</el-descriptions-item>
        <el-descriptions-item label="内容" :span="2">
          <div class="message-content">{{ detailData.content || '-' }}</div>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { Search, RefreshLeft, Finished, Delete, Brush } from '@element-plus/icons-vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { useRoute } from 'vue-router';
import {
  getMyMessages,
  getUnreadCount,
  markMessageRead,
  markAllMessagesRead,
  deleteMessages,
  clearMessages
} from '@/api/systemMessage';
import { messageSourceLabel } from '@/utils/messageSource';
import { hasPermission, ensurePermission } from '@/utils/permission';
// 站内信变更广播：已读/删除/清空后让顶栏铃铛未读数同步，避免角标停留在旧值
import { emitMessagesChanged, onMessagesChanged } from '@/utils/messageEvents';

// @AI-GEN:2026-10-27 [NEW] by [GLM] wenzhenjian 支持 route.query 初始化筛选（终端告警弹窗"查看全部"跳转：未读+监控告警）
const route = useRoute();

const messageList = ref([]);
const loading = ref(false);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);
const unreadCount = ref(0);
// 表格多选：批量删除依据；清空/删除后需清空勾选，避免残留已失效的行引用
const tableRef = ref(null);
const selection = ref([]);
const clearing = ref(false);

// 本页发起的变更置位：事件回调里跳过列表重载（本页已自行刷新），避免重复请求
let selfChange = false;
function notifyMessagesChanged() {
  selfChange = true;
  emitMessagesChanged();
  selfChange = false;
}

const queryForm = reactive({
  readFlag: route.query.readFlag !== undefined ? Number(route.query.readFlag) : null,
  msgType: route.query.msgType || null
});

const detailVisible = ref(false);
const detailData = ref(null);
async function loadMessages() {
  loading.value = true;
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value };
    if (queryForm.readFlag !== null && queryForm.readFlag !== '') params.readFlag = queryForm.readFlag;
    if (queryForm.msgType) params.msgType = queryForm.msgType;
    const res = await getMyMessages(params);
    messageList.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (error) {
    console.warn('[SysMessage] 系统消息加载失败', error);
    // 消息列表加载失败仅提示（拦截器已输出错误详情），无需中断页面
    ElMessage.error('获取系统消息失败');
  } finally {
    loading.value = false;
  }
}

async function refreshUnread() {
  try {
    const res = await getUnreadCount();
    unreadCount.value = Number(res.data) || 0;
  } catch {
    unreadCount.value = 0;
  }
}

function handleSearch() {
  pageNum.value = 1;
  loadMessages();
}

function handleReset() {
  queryForm.readFlag = null;
  queryForm.msgType = null;
  handleSearch();
}

async function handleView(row) {
  detailData.value = row;
  detailVisible.value = true;
  // 打开详情即已读（保持原行为）
  if (row.readFlag === 0) {
    try {
      await markMessageRead(row.id);
      row.readFlag = 1;
      // 广播而非只刷本页：顶栏铃铛订阅同一事件，立即同步未读数
      notifyMessagesChanged();
    } catch {
      // 已读标记失败不阻断查看
    }
  }
}

function handleMarkAllRead() {
  ElMessageBox.confirm('确定将全部消息标记为已读吗？', '提示', { type: 'info' })
    .then(async () => {
      try {
        await markAllMessagesRead();
        ElMessage.success('已全部标记为已读');
        loadMessages();
        notifyMessagesChanged();
      } catch (error) {
        ElMessage.error(error.message || '操作失败');
      }
    })
    .catch(() => {});
}

/** 行点击打开详情；勾选列点击只做选择，不弹详情 */
function handleRowClick(row, column) {
  if (column?.type === 'selection') return;
  handleView(row);
}

function handleSelectionChange(rows) {
  selection.value = rows || [];
}

/** 删除后回到列表：当前页删空且不在第一页时回退一页，避免停留在空白页 */
async function reloadAfterRemove() {
  await loadMessages();
  if (messageList.value.length === 0 && pageNum.value > 1) {
    pageNum.value -= 1;
    await loadMessages();
  }
  tableRef.value?.clearSelection();
  selection.value = [];
  notifyMessagesChanged();
}

/** 勾选删除：单条与批量共用同一接口，这里按勾选 ID 一次提交 */
async function handleBatchDelete() {
  if (!ensurePermission('sys-message:delete')) return;
  const ids = selection.value.map(row => row.id);
  if (!ids.length) {
    ElMessage.warning('请先选择要删除的消息');
    return;
  }
  ElMessageBox.confirm(`确认删除选中的 ${ids.length} 条消息吗？该操作不可恢复。`, '删除消息', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  })
    .then(async () => {
      try {
        await deleteMessages(ids);
        ElMessage.success('删除成功');
        await reloadAfterRemove();
      } catch (error) {
        ElMessage.error(error.message || '删除失败');
      }
    })
    .catch(() => {});
}

/** 行内删除：只提交当前行 ID */
async function handleRowDelete(row) {
  if (!ensurePermission('sys-message:delete')) return;
  ElMessageBox.confirm('确认删除该条消息吗？该操作不可恢复。', '删除消息', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  })
    .then(async () => {
      try {
        await deleteMessages([row.id]);
        ElMessage.success('删除成功');
        await reloadAfterRemove();
      } catch (error) {
        ElMessage.error(error.message || '删除失败');
      }
    })
    .catch(() => {});
}

/** 清空消息：忽略列表页筛选，删除当前用户的全部消息 */
async function handleClearAll() {
  if (!ensurePermission('sys-message:clear')) return;
  ElMessageBox.confirm('清空后将删除你的全部消息，且无法恢复，确定继续吗？', '清空消息', {
    type: 'warning',
    confirmButtonText: '清空',
    cancelButtonText: '取消'
  })
    .then(async () => {
      clearing.value = true;
      try {
        await clearMessages();
        ElMessage.success('已清空全部消息');
        pageNum.value = 1;
        await reloadAfterRemove();
      } catch (error) {
        ElMessage.error(error.message || '清空失败');
      } finally {
        clearing.value = false;
      }
    })
    .catch(() => {});
}

function levelLabel(level) {
  const map = { INFO: '一般', WARN: '重要', HIGH: '紧急' };
  return map[level] || '一般';
}

function levelTag(level) {
  const map = { INFO: 'info', WARN: 'warning', HIGH: 'danger' };
  return map[level] || 'info';
}

function formatTime(time) {
  return formatDateTime(time, '-');
}

// 订阅站内信变更（顶栏铃铛里标记已读/全部已读时，本页未读数与列表同步）
let unsubscribeMessagesChanged = null;

onMounted(() => {
  loadMessages();
  refreshUnread();
  unsubscribeMessagesChanged = onMessagesChanged(() => {
    refreshUnread();
    // 本页发起的变更已自行刷新列表，只补未读数
    if (!selfChange) loadMessages();
  });
});

onBeforeUnmount(() => {
  if (unsubscribeMessagesChanged) unsubscribeMessagesChanged();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.unread-title {
  font-weight: 600;
}

.message-content {
  white-space: pre-wrap;
  word-break: break-all;
  line-height: 1.6;
}
</style>
