<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar：删除注释死代码、S6819 role=button 的 div 改真 <a> 链接卡片、S9440 动画包 prefers-reduced-motion（行为不变）-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：授权看板「设为首页」按钮补 :loading（setHomeLoadingId），配合 api 层豁免全局遮罩-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 已发布面板空态占位图标蓝色改绿色，对齐全站主色-->
<!--AI-GEN:2026-10-22 [MOD] by [GLM] CHB-->
<template>
  <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页驾驶舱视图：个人 > 角色组 > 全局 三级解析命中时全屏展示）-->
  <div v-if="homePanelData && showHomePanelView" class="home-panel-wrap">
    <!--AI-GEN:2026-10-22 [MOD] by [GLM] CHB-->
    <div class="home-panel-stage">
      <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（:key 随面板切换强制重建：Renderer 仅 onMounted 拉数，无 key 时换面板只更新标题不重载数据）-->
      <PanelCanvasRenderer :key="String(homePanelData.id || 'none')" :panel="homePanelData" mode="fit" />
    </div>
  </div>

  <div v-else class="dashboard-container">
    <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（存在首页驾驶舱时的回入口）-->
    <el-alert
      v-if="homePanelData && !showHomePanelView"
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 12px"
    >
      <template #title>
        当前为工作台视图，您的首页驾驶舱是「{{ homePanelData.name }}」
        <!--AI-GEN:2026-10-16 [FIX] by [GLM] ZR（返回时重新拉取首页驾驶舱，避免旧数据）-->
        <el-button link type="primary" size="small" @click="backToHomePanel">返回首页驾驶舱</el-button>
      </template>
    </el-alert>

    <!-- 知识库统计卡片已移除（业务需求：不再调用 /api/rag/stats/overview） -->

    <!-- 当前用户获准查看的 BI 看板 -->
    <el-row :gutter="16" class="published-panels-row">
      <el-col :span="24">
        <el-card shadow="hover">
          <template #header>
            <div class="published-panels-header">
              <!--AI-GEN:2026-11-11 [MOD] by [GLM] ZR（默认页文案：「我的看板」改「我的驾驶舱」）-->
              <span style="font-weight: 600">我的驾驶舱</span>
              <el-button link type="primary" :loading="publishedPanelsLoading" @click="loadPublishedPanels"
                >刷新</el-button>
            </div>
          </template>
          <div v-if="publishedPanelsLoading" class="published-panels-loading">正在加载驾驶舱...</div>
          <el-empty v-else-if="publishedPanels.length === 0" description="暂无授权驾驶舱" :image-size="72" />
          <div v-else class="published-panel-grid">
            <a
              v-for="panel in publishedPanels"
              :key="panel.id"
              class="published-panel-item"
              :href="publishedPanelHref(panel)"
              target="_blank"
              rel="noopener noreferrer"
              @click="openPublishedPanel(panel, $event)"
            >
              <div class="published-panel-preview">
                <img v-if="panel.snapshot" :src="panel.snapshot" :alt="panel.name" />
                <div v-else class="published-panel-placeholder">
                  <el-icon :size="32"><Monitor /></el-icon>
                </div>
              </div>
              <div class="published-panel-name" :title="panel.name">
                <span class="published-panel-name-text">{{ panel.name }}</span>
                <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（设为首页按钮常显；当前首页显示标签）-->
                <el-tag v-if="currentHomeId === String(panel.id)" class="current-home-tag" size="small" type="success"
                  >当前首页</el-tag
                >
                <el-button
                  v-else
                  class="set-home-btn"
                  link
                  type="primary"
                  size="small"
                  :loading="setHomeLoadingId === String(panel.id)"
                  @click.stop="handleSetHome(panel)"
                  >设为首页</el-button>
              </div>
            </a>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 底部信息 -->
    <el-row :gutter="16" style="margin-top: 16px">
      <el-col :span="24">
        <el-card shadow="hover">
          <template #header>
            <span style="font-weight: 600">当前用户</span>
          </template>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="用户名">{{ userStore.userInfo?.username }}</el-descriptions-item>
            <el-descriptions-item label="姓名">{{ userStore.userInfo?.realName }}</el-descriptions-item>
            <el-descriptions-item label="邮箱">{{ userStore.userInfo?.email || '-' }}</el-descriptions-item>
            <el-descriptions-item label="手机">{{ userStore.userInfo?.phone || '-' }}</el-descriptions-item>
            <el-descriptions-item label="上次登录" :span="2">{{
              formatDateTime(userStore.userInfo?.lastLoginTime) || '-'
            }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { ref, watch, onMounted, onBeforeUnmount } from 'vue';
import { ElMessage } from 'element-plus';
import { useRouter } from 'vue-router';
import { getMyPublishedPanels, getHomePanel, setPanelHomeScope } from '@/api/bi'; //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR（首页切换驾驶舱）
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页驾驶舱渲染）
import PanelCanvasRenderer from '@/views/bi/dashboard/components/PanelCanvasRenderer.vue';
import { mainFlush, exitCockpitTick } from '@/layout/mainFlush'; //AI-GEN:2026-10-22 [NEW] by [GLM] CHB
import { useUserStore } from '@/store/user';
import { Monitor } from '@element-plus/icons-vue';
import { formatDateTime } from '@/utils/formatDate'; // Required for userInfo.lastLoginTime display
import { hasApiAccess } from '@/utils/permission'; //@AI-GEN:2026-10-25 [NEW] by [GLM] CHB

const userStore = useUserStore();
const router = useRouter();
const publishedPanels = ref([]);
const publishedPanelsLoading = ref(false);

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页驾驶舱状态）
const homePanelData = ref(null);
const showHomePanelView = ref(true);
// 当前首页 ID（看板卡片「当前首页」标签/按钮切换）；随 loadHomePanel 同一响应维护，不再单独调 panel/home
const currentHomeId = ref('');

const loadHomePanel = async () => {
  //AI-GEN:2026-10-25 [MOD] by [GLM] CHB（无 /api/bi 路径权限的角色不请求首页驾驶舱：
  // panel/home 必 403 弹"没有操作权限"，直接走"我的看板"回退视图，其数据走豁免接口）
  if (!hasApiAccess('/api/bi/panel/home')) {
    homePanelData.value = null;
    currentHomeId.value = '';
    return;
  }
  try {
    const res = await getHomePanel();
    currentHomeId.value = res.data && res.data.id ? String(res.data.id) : '';
    if (res.data && res.data.id) {
      homePanelData.value = res.data;
      // PanelCanvasRenderer 需要 charts 字段（接口已含 charts+designs）
      if (!Array.isArray(homePanelData.value.charts)) homePanelData.value.charts = [];
      showHomePanelView.value = true;
    } else {
      homePanelData.value = null;
    }
  } catch (error) {
    console.error('加载首页驾驶舱失败:', error);
    homePanelData.value = null;
    currentHomeId.value = '';
  }
};

// 返回首页驾驶舱：重新拉取最新首页数据（个人设置可能已变更）//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
const backToHomePanel = async () => {
  await loadHomePanel();
  showHomePanelView.value = true;
};

// 驾驶舱视图通栏（去主内容区内边距），工作台视图恢复 //AI-GEN:2026-10-22 [NEW] by [GLM] CHB
watch(
  [homePanelData, showHomePanelView],
  ([data, show]) => {
    mainFlush.value = !!(data && show);
  },
  { immediate: true }
);

// 顶栏「进入工作台」按钮 → 切到工作台视图 //AI-GEN:2026-10-22 [NEW] by [GLM] CHB
watch(exitCockpitTick, () => {
  showHomePanelView.value = false;
});

const loadPublishedPanels = async () => {
  publishedPanelsLoading.value = true;
  try {
    const res = await getMyPublishedPanels();
    publishedPanels.value = Array.isArray(res.data) ? res.data : [];
  } catch (error) {
    console.error('加载授权看板失败:', error);
  } finally {
    publishedPanelsLoading.value = false;
  }
};

// 设为首页：写当前用户的 USER 级首页绑定（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 按钮行级转圈（确认无需弹窗，点击即置位）
const setHomeLoadingId = ref('');
const handleSetHome = async panel => {
  setHomeLoadingId.value = String(panel.id);
  try {
    await setPanelHomeScope(panel.id, { scopeType: 'USER' });
    ElMessage.success(`已将「${panel.name}」设为首页`);
    currentHomeId.value = String(panel.id);
    await loadPublishedPanels();
  } catch (e) {
    console.error(e);
  } finally {
    setHomeLoadingId.value = '';
  }
};

// 卡片改为原生 <a>（Sonar S6819）：href 供键盘/中键等原生行为，点击仍走原 window.open 逻辑（preventDefault 避免双开）
const publishedPanelHref = panel => router.resolve({ name: 'BiAuthorizedView', params: { panelId: panel.id } }).href;
const openPublishedPanel = (panel, event) => {
  event.preventDefault();
  const route = router.resolve({ name: 'BiAuthorizedView', params: { panelId: panel.id } });
  window.open(route.href, '_blank', 'noopener,noreferrer');
};

// 首页仅展示我的看板和当前用户信息；统计卡片、技术栈卡片已按需求移除。

onMounted(() => {
  loadHomePanel();
  loadPublishedPanels();
  // 设置个人驾驶舱（右上角弹窗）保存/恢复后刷新首页驾驶舱 //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
  window.addEventListener('bi:home-changed', loadHomePanel);
});
onBeforeUnmount(() => {
  window.removeEventListener('bi:home-changed', loadHomePanel);
  mainFlush.value = false; // 离开页面复位通栏，避免其他页面丢失内边距
});
</script>

<style scoped>
/*AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页驾驶舱样式）*/
.home-panel-wrap {
  display: flex;
  flex-direction: column;
  /* 高度随画布真实内容（画布按宽度等比缩放，超出视口时在主内容区内滚动），不再按视口截断 */
  min-height: calc(100vh - 130px);
}
/* 画布自带背景与留白（panelStyle），外层不加边框/内边距/裁剪；标题栏已移除，「进入工作台」在顶栏 */
.home-panel-stage {
  flex: none;
}
.dashboard-container {
  padding: 0;
}
.stat-row {
  margin-bottom: 0;
}
.published-panels-row {
  margin-top: 16px;
}
.published-panels-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.published-panels-loading {
  min-height: 112px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ai-text-secondary);
}
.published-panel-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 16px;
}
.published-panel-item {
  display: block;
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  cursor: pointer;
  text-decoration: none;
  color: inherit;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9440 悬停位移动画仅在用户未偏好减弱动效时启用 */
@media (prefers-reduced-motion: no-preference) {
  .published-panel-item {
    transition:
      box-shadow 0.2s,
      transform 0.2s;
  }
  .published-panel-item:hover,
  .published-panel-item:focus-visible {
    transform: translateY(-2px);
  }
}
.published-panel-item:hover,
.published-panel-item:focus-visible {
  outline: none;
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.12);
}
.published-panel-preview {
  height: 112px;
  overflow: hidden;
  background: #1a1a2e;
}
.published-panel-preview img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.published-panel-placeholder {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ai-color-primary);
}
.published-panel-name {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 9px 12px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ai-text-primary);
}
.published-panel-name-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.published-panel-name .current-home-tag {
  flex-shrink: 0;
}
.published-panel-name .set-home-btn {
  position: absolute;
  right: 8px;
  top: 50%;
  transform: translateY(-50%);
  padding: 2px 6px;
  background: var(--ai-bg-card);
  border-radius: 4px;
  opacity: 0;
  transition: opacity 0.2s;
}
.published-panel-item:hover .set-home-btn {
  opacity: 1;
}
.stat-card {
  border-radius: 8px;
}
.stat-card :deep(.el-card__body) {
  padding: 20px;
}
.stat-content {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.stat-info {
  flex: 1;
}
.stat-value {
  font-size: 28px;
  font-weight: 700;
  color: var(--ai-text-primary);
  line-height: 1.2;
}
.stat-label {
  font-size: 13px;
  color: var(--ai-text-secondary);
  margin-top: 4px;
}
</style>
