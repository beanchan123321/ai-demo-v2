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
          <el-select v-model="queryForm.msgType" placeholder="全部" clearable style="width: 130px" @change="handleSearch">
            <el-option label="监控告警" value="ALARM" />
            <el-option label="通知" value="NOTICE" />
          </el-select>
        </el-form-item>
        <el-form-item>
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

    <el-card shadow="never" class="tm-card ai-card-tech">
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="messageList"
        :loading="loading"
        selectable
        title-prop="title"
        :status-prop="row => ({ label: row.readFlag === 1 ? '已读' : '未读', type: row.readFlag === 1 ? 'success' : 'warning' })"
        :fields="[
          { label: '类型', formatter: row => (row.msgType === 'ALARM' ? '监控告警' : '通知') },
          { label: '级别', formatter: row => levelLabel(row.level) },
          { label: '来源', formatter: row => messageSourceLabel(row.source) },
          { label: '时间', formatter: row => formatTime(row.createTime) }
        ]"
        :row-actions="row => [
          { key: 'view', label: '查看', handler: () => handleView(row) },
          { key: 'delete', label: '删除', danger: true, visible: hasPermission('sys-message:delete'), handler: () => handleRowDelete(row) }
        ]"
        :page-num="pageNum"
        :page-size="pageSize"
        :total="total"
        @row-click="handleRowClick"
        @selection-change="handleSelectionChange"
        @update:page-num="val => { pageNum = val; loadMessages(); }"
      />
      <el-table
        v-else
        ref="tableRef"
        :data="messageList"
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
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
        <el-table-column label="操作" width="130" align="right" class-name="tm-op-cell">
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

      <div v-if="!isMobile" class="pagination-container tm-pagination">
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

    <el-drawer v-model="detailVisible" :title="detailData?.title || '消息详情'" size="min(92vw, 640px)" class="ai-drawer">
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
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Finished, Delete, Brush } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
import { useRoute } from 'vue-router';
import {
  getMyMessages,
  getUnreadCount,
  markMessageRead,
  markAllMessagesRead,
  deleteMessages,
  clearMessages
} from '@web/shared/src/api/systemMessage';
import { messageSourceLabel } from '@web/shared/src/utils/messageSource';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
// 站内信变更广播：已读/删除/清空后让顶栏铃铛未读数同步，避免角标停留在旧值
import { emitMessagesChanged, onMessagesChanged } from '@web/shared/src/utils/messageEvents';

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
    notifyError('获取系统消息失败');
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
        notifySuccess('已全部标记为已读');
        loadMessages();
        notifyMessagesChanged();
      } catch (error) {
        notifyError(error.message || '操作失败');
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
    notifyWarning('请先选择要删除的消息');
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
        notifySuccess('删除成功');
        await reloadAfterRemove();
      } catch (error) {
        notifyError(error.message || '删除失败');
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
        notifySuccess('删除成功');
        await reloadAfterRemove();
      } catch (error) {
        notifyError(error.message || '删除失败');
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
        notifySuccess('已清空全部消息');
        pageNum.value = 1;
        await reloadAfterRemove();
      } catch (error) {
        notifyError(error.message || '清空失败');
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

let _autoFilterTimer = null;
watch(() => [queryForm.readFlag, queryForm.msgType], () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => handleSearch(), 300);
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
