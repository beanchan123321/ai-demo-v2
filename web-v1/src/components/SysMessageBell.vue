<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：MouseEvent 消息项补键盘可达性、S7781 replaceAll；S6819 消息项移除冗余 role="button"（保留 tabindex/keydown 键盘可达性）-->
<!-- //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 消息详情来源英文服务码转中文显示 -->
<template>
  <div class="sys-message-bell">
    <el-popover placement="bottom" :width="380" trigger="click" popper-class="sys-message-popover" @show="loadRecent">
      <template #reference>
        <span class="bell-trigger" title="系统消息">
          <el-badge :value="unreadCount" :hidden="unreadCount === 0" :max="99">
            <el-icon :size="18"><Bell /></el-icon>
          </el-badge>
        </span>
      </template>

      <div class="popover-header">
        <span>我的消息</span>
        <el-button v-if="unreadCount > 0" link type="primary" size="small" @click="markAllRead">全部已读</el-button>
      </div>

      <div v-if="recentMessages.length === 0" class="popover-empty">暂无消息</div>

      <div v-else class="message-list">
        <div
          v-for="m in recentMessages"
          :key="m.id"
          class="message-item"
          :class="{ unread: m.readFlag === 0 }"
          role="button" tabindex="0"
          @click="openMessage(m)"
          @keydown.enter="openMessage(m)"
        >
          <div class="message-item-title">
            <el-tag :type="m.msgType === 'ALARM' ? 'danger' : 'info'" size="small">
              {{ m.msgType === 'ALARM' ? '告警' : '通知' }}
            </el-tag>
            <span class="title-text">{{ m.title }}</span>
            <el-badge v-if="m.readFlag === 0" is-dot class="unread-dot" />
          </div>
          <div class="message-item-time">{{ formatTime(m.createTime) }}</div>
        </div>
      </div>

      <div class="popover-footer">
        <el-button link type="primary" size="small" @click="goMessagePage">查看全部</el-button>
      </div>
    </el-popover>

    <el-dialog v-model="detailVisible" :title="detailData?.title || '消息详情'" width="560px" append-to-body>
      <el-descriptions v-if="detailData" :column="2" border size="small">
        <el-descriptions-item label="类型">
          <el-tag :type="detailData.msgType === 'ALARM' ? 'danger' : 'info'" size="small">
            {{ detailData.msgType === 'ALARM' ? '监控告警' : '通知' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="级别">{{ levelLabel(detailData.level) }}</el-descriptions-item>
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
import { ref, onMounted, onBeforeUnmount } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Bell } from '@element-plus/icons-vue';
import { getMyMessages, getUnreadCount, markMessageRead, markAllMessagesRead } from '@/api/systemMessage';
import { messageSourceLabel } from '@/utils/messageSource';
// 站内信变更广播：列表页删除/清空/已读后本铃铛立即同步角标，不必等 60s 轮询
import { emitMessagesChanged, onMessagesChanged } from '@/utils/messageEvents';

const router = useRouter();
const unreadCount = ref(0);
const recentMessages = ref([]);
const detailVisible = ref(false);
const detailData = ref(null);
let pollTimer = null;

async function refreshUnread() {
  try {
    const res = await getUnreadCount();
    unreadCount.value = Number(res.data) || 0;
  } catch {
    // 角标轮询失败静默忽略，不打扰用户
  }
}

async function loadRecent() {
  try {
    const res = await getMyMessages({ pageNum: 1, pageSize: 5 });
    recentMessages.value = res.data?.records || [];
  } catch {
    recentMessages.value = [];
  }
}

async function openMessage(message) {
  detailData.value = message;
  detailVisible.value = true;
  // 打开详情即已读（保持原行为）
  if (message.readFlag === 0) {
    try {
      await markMessageRead(message.id);
      message.readFlag = 1;
      // 广播给列表页与角标（本组件的订阅回调会刷新未读数与最近消息）
      emitMessagesChanged();
    } catch {
      // 已读标记失败不阻断查看
    }
  }
}

async function markAllRead() {
  try {
    await markAllMessagesRead();
    ElMessage.success('已全部标记为已读');
    // 订阅回调统一刷新未读数与最近消息
    emitMessagesChanged();
  } catch (error) {
    ElMessage.error(error.message || '操作失败');
  }
}

function goMessagePage() {
  router.push('/system/message');
}

function levelLabel(level) {
  const map = { INFO: '一般', WARN: '重要', HIGH: '紧急' };
  return map[level] || '一般';
}

function formatTime(time) {
  return formatDateTime(time, '-');
}

// 订阅站内信变更（列表页删除/清空/已读、终端告警弹窗已读）：立即刷新角标与最近消息
let unsubscribeMessagesChanged = null;

onMounted(() => {
  refreshUnread();
  pollTimer = setInterval(refreshUnread, 60_000);
  unsubscribeMessagesChanged = onMessagesChanged(() => {
    refreshUnread();
    loadRecent();
  });
});

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer);
  if (unsubscribeMessagesChanged) unsubscribeMessagesChanged();
});
</script>

<style scoped>
.sys-message-bell {
  display: inline-flex;
  align-items: center;
  margin-right: 16px;
}

.bell-trigger {
  display: inline-flex;
  align-items: center;
  cursor: pointer;
  color: var(--el-text-color-primary);
  padding: 4px;
}

.popover-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.popover-empty {
  padding: 24px 0;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.message-list {
  max-height: 300px;
  overflow-y: auto;
}

.message-item {
  padding: 8px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  cursor: pointer;
}

.message-item:last-child {
  border-bottom: none;
}

.message-item:hover {
  background: var(--el-fill-color-light);
}

.message-item-title {
  display: flex;
  align-items: center;
  gap: 6px;
}

.message-item.unread .title-text {
  font-weight: 600;
}

.title-text {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
}

.unread-dot {
  flex: none;
}

.message-item-time {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.popover-footer {
  padding-top: 8px;
  text-align: center;
  border-top: 1px solid var(--el-border-color-lighter);
}

.message-content {
  white-space: pre-wrap;
  word-break: break-all;
  line-height: 1.6;
}
</style>
