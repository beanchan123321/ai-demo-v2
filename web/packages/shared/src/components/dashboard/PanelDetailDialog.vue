<template>
  <el-drawer
    v-model="visible"
    :title="`驾驶舱详情 - ${panel?.name || ''}`" size="min(92vw, 860px)"
    :close-on-click-modal="false"
    destroy-on-close
    class="ai-drawer panel-detail-dialog"
  >
    <div class="detail-body" v-loading="loading">
      <!-- 快照预览区 -->
      <div class="snapshot-stage">
        <img v-if="snapshot" :src="snapshot" class="snapshot-image" alt="大屏快照" />
        <div v-else class="snapshot-placeholder">
          <el-icon :size="56" color="var(--ai-color-primary)"><Monitor /></el-icon>
          <div class="placeholder-text">暂无快照，点击「更新快照」生成当前设计器样式</div>
        </div>
        <div class="status-tags">
          <el-tag :type="panel?.status === 'published' ? 'success' : 'info'" size="small">
            {{ panel?.status === 'published' ? '已发布' : '草稿' }}
          </el-tag>
          <el-tag v-if="panel?.isHome === 1" type="warning" size="small">首页驾驶舱</el-tag>
          
          <el-tag v-if="isMyHome" type="success" size="small">我的首页</el-tag>
          
          <el-tag v-if="inheritedHomeTagText" type="warning" size="small">{{ inheritedHomeTagText }}</el-tag>
          
          <el-tag v-if="isDefaultPanel" type="primary" size="small">系统内置</el-tag>
        </div>
      </div>

      <!-- 元信息 -->
      <el-descriptions :column="3" size="small" border class="detail-meta">
        <el-descriptions-item label="画布尺寸">{{ canvasSizeText }}</el-descriptions-item>
        <el-descriptions-item label="图表数量">{{ chartCount }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ panel?.updateTime || '-' }}</el-descriptions-item>
        
        
        <el-descriptions-item v-if="canEdit" label="发布范围" :span="3">
          
          <div v-loading="publishInfoLoading" style="min-height: 24px">
            <template v-if="publishInfo">
              <el-tag v-if="!publishInfo.publishScope" size="small" type="info">未发布</el-tag>
              <template v-else>
                <el-tag size="small" type="success">{{ scopeLabel(publishInfo.publishScope) }}</el-tag>
                <template v-if="publishInfo.publishScope === 'SELECTED'">
                  <el-tag v-for="u in publishInfo.users" :key="u.id" size="small" style="margin-left: 6px">
                    {{ u.realName || u.username || `用户${u.id}` }}</el-tag
                  >
                  <span v-if="!publishInfo.users?.length" class="scope-empty">（名单为空）</span>
                </template>
                <template v-if="publishInfo.publishScope === 'ROLE'">
                  <el-tag
                    v-for="r in publishInfo.roles"
                    :key="r.id"
                    size="small"
                    type="warning"
                    style="margin-left: 6px"
                  >
                    {{ r.name || `角色${r.id}` }}</el-tag
                  >
                  <span v-if="!publishInfo.roles?.length" class="scope-empty">（名单为空）</span>
                </template>
                <template v-if="publishInfo.publishScope === 'ROLE_GROUP'">
                  <el-tag
                    v-for="g in publishInfo.roleGroups"
                    :key="g.id"
                    size="small"
                    type="warning"
                    style="margin-left: 6px"
                  >
                    {{ g.name || `角色组${g.id}` }}</el-tag
                  >
                  <span v-if="!publishInfo.roleGroups?.length" class="scope-empty">（名单为空）</span>
                </template>
              </template>
            </template>
          </div>
        </el-descriptions-item>
      </el-descriptions>
    </div>

    <!-- 操作栏 -->
    <template #footer>
      <div class="detail-actions">
        <el-button
          type="primary"
          :loading="snapshotting"
          @click="handleUpdateSnapshot"
          v-if="hasPermission('bi:panel:edit') && canEdit"
        >
          <el-icon><Refresh /></el-icon>更新快照
        </el-button>
        
        <el-button
          :type="isMyHome ? 'default' : 'success'"
          :loading="myHomeSetting"
          @click="handleToggleMyHome"
          v-if="panelStatus === 'published'"
        >
          <el-icon><HomeFilled /></el-icon>{{ isMyHome ? '取消我的首页' : '设为我的首页' }}
        </el-button>
        
        <el-button
          type="primary"
          plain
          :loading="defaultSaving"
          @click="handleToggleDefault"
          v-if="canEdit && hasPermission('bi:panel:set-default') && (isDefaultPanel || panelStatus === 'published')"
        >
          <el-icon><Star /></el-icon>{{ isDefaultPanel ? '取消系统内置' : '设为系统内置' }}
        </el-button>
        <el-button
          :loading="exporting"
          @click="handleExportTemplate"
          v-if="hasPermission('bi:panel:export') && canEdit"
        >
          <el-icon><Download /></el-icon>下载模板
        </el-button>
        <el-button @click="handlePreview">
          <el-icon><View /></el-icon>预览
        </el-button>
        <el-button
          type="danger"
          plain
          :loading="deleting"
          @click="handleDelete"
          v-if="hasPermission('bi:panel:delete') && canEdit && !isDefaultPanel"
          title="系统内置驾驶舱不可删除"
        >
          <el-icon><Delete /></el-icon>删除
        </el-button>
        <el-button type="primary" @click="handleEdit" v-if="hasPermission('bi:panel:edit') && canEdit">
          <el-icon><Edit /></el-icon>编辑
        </el-button>
      </div>
    </template>

    <!-- 离屏渲染容器：仅更新快照时挂载，截图后销毁 -->
    <PanelCanvasRenderer
      v-if="snapshotting && renderPanel"
      :key="renderKey"
      ref="rendererRef"
      :panel="renderPanel"
      mode="offscreen"
      @rendered="handleRendered"
    />

    
    <PanelPreviewDialog :panel="previewPanel" @update:panel="previewPanel = $event" />
  </el-drawer>
</template>

<script setup>
// ── 发布范围──
const publishInfo = ref(null);
const publishInfoLoading = ref(false);
const SCOPE_LABELS = { ALL: '全部用户', SELECTED: '指定用户', ROLE: '指定角色', ROLE_GROUP: '指定角色组' };
const scopeLabel = s => SCOPE_LABELS[s] || s;
let publishSeq = 0;
const loadPublishInfo = async panelId => {
  const seq = ++publishSeq;
  publishInfo.value = null;
  if (!panelId) {
    // 空面板同样复位 loading：seq 已递增，在途请求的 finally 会被跳过，不复位会卡在加载态（OCR low）
    publishInfoLoading.value = false;
    return;
  }
  publishInfoLoading.value = true;
  try {
    const res = await getPanelPublishInfo(panelId);
    if (seq !== publishSeq) return; // 面板已切换，丢弃过期响应
    publishInfo.value = res.data || null;
  } catch (e) {
    if (seq === publishSeq) console.error('加载发布范围失败:', e);
  } finally {
    if (seq === publishSeq) publishInfoLoading.value = false; // 面板已切换时由最新请求收尾
  }
};
/**
 * 大屏详情弹窗 —— 驾驶舱快照预览页，不在此处进行组件编辑。
 *
 * 操作：更新快照（离屏渲染最新设计器样式并截图落库，仅创建者）/
 * 设为/取消我的首页（个人自助切换，需已发布）/
 * 设为/取消系统内置（默认驾驶舱，全局唯一，需已发布，仅创建者）/
 * 下载模板（zip，独立副本，仅创建者）/ 预览（全屏预览弹窗）/
 * 删除（二次确认，仅创建者）/ 编辑（进入设计器，仅创建者）。
 */
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
import {
  deletePanel,
  exportPanelTemplate,
  getPanelById,
  updatePanel,
  getPanelPublishInfo,
  setPanelDefault,
  unsetPanelDefault,
  setPanelHomeScope,
  getHomePanel,
  deleteHomeScope
} from '@web/shared/src/api/bi';
import { useUserStore } from '@web/shared/src/store/user';
import PanelCanvasRenderer from './PanelCanvasRenderer.vue';
import PanelPreviewDialog from './PanelPreviewDialog.vue';

const userStore = useUserStore();
const myUserId = computed(() => userStore.userInfo?.id ?? null);

const props = defineProps({
  /** 列表卡片数据（含 id/name/snapshot/status/isHome） */
  panel: { type: Object, default: null }
});
const emit = defineEmits(['update:panel', 'updated', 'deleted']);

const router = useRouter();
const visible = computed({
  get: () => !!props.panel,
  set: value => {
    if (!value) emit('update:panel', null);
  }
});

const loading = ref(false);
const snapshotting = ref(false);
const exporting = ref(false);
const deleting = ref(false);
const defaultSaving = ref(false);
const isDefaultPanel = ref(false);
// 非创建者/admin 时隐藏全部写操作按钮，仅保留预览与"设为我的首页"
const canEdit = ref(true);
const isMyHome = ref(false);
const effectiveHomeId = ref('');
const effectiveHomeSource = ref('');
const myHomeSetting = ref(false);
const previewPanel = ref(null);
const snapshot = ref('');
const renderPanel = ref(null);
const renderKey = ref(0);
const rendererRef = ref(null);
let snapshotRequested = false;
let snapshotTargetPanelId = '';

const chartCount = computed(() => renderPanel.value?.charts?.length ?? 0);
const canvasSizeText = computed(() => {
  if (!renderPanel.value?.panelStyle) return '-';
  try {
    const style = JSON.parse(renderPanel.value.panelStyle);
    return `${style.width} × ${style.height}`;
  } catch {
    return '-';
  }
});
/** 详情接口优先，回退列表行状态：决定“设为系统内置”是否可点（后端要求已发布） */
const panelStatus = computed(() => renderPanel.value?.status || props.panel?.status);

let detailSeq = 0;
const loadDetail = async () => {
  if (!props.panel?.id) return;
  const seq = ++detailSeq;
  loading.value = true;
  try {
    const res = await getPanelById(props.panel.id);
    if (seq !== detailSeq) return; // 响应落地前面板已切换，丢弃过期响应，防止快照/详情错位
    renderPanel.value = res.data;
    snapshot.value = res.data?.snapshot || '';
    isDefaultPanel.value = res.data?.isDefault === 1;
    canEdit.value = res.data?.canEdit !== false;
  } catch (e) {
    if (seq !== detailSeq) return; // 过期请求的失败不弹错、不清理新面板的 loading
    console.error(e);
    notifyError('加载驾驶舱详情失败');
  } finally {
    if (seq === detailSeq) loading.value = false;
  }
};

// 若按实际首页判定，详情弹窗会一直显示「取消我的首页」且点击无效果
const HOME_SOURCE_LABELS = { GLOBAL: '全局', ROLE_GROUP: '角色组', ROLE: '角色', DEFAULT: '系统内置' };
const homeSourceLabel = source => HOME_SOURCE_LABELS[source] || '';
const loadMyHomeState = async () => {
  try {
    const res = await getHomePanel();
    const panelId = props.panel?.id == null ? '' : String(props.panel.id);
    effectiveHomeId.value = res.data?.id ? String(res.data.id) : '';
    effectiveHomeSource.value = res.data?.homeSource || '';
    isMyHome.value = !!(res.data?.personalHomeId && panelId && String(res.data.personalHomeId) === panelId);
  } catch (e) {
    console.warn('[PanelDetailDialog] 首页发布状态加载失败', e);
    // 发布信息加载失败按「无首页」降级展示（拦截器已统一提示），弹窗其余功能不受影响
    isMyHome.value = false;
    effectiveHomeId.value = '';
    effectiveHomeSource.value = '';
  }
};
/** 实际生效但来自继承（非个人绑定、非全局 isHome 角标）时的提示角标 */
const inheritedHomeTagText = computed(() => {
  if (!props.panel?.id || effectiveHomeId.value !== String(props.panel.id)) return '';
  const source = effectiveHomeSource.value;
  if (!source || source === 'USER' || source === 'GLOBAL') return '';
  return `当前首页（${homeSourceLabel(source)}）`;
});

watch(
  () => props.panel?.id,
  id => {
    if (!id) return;
    isDefaultPanel.value = props.panel?.isDefault === 1;
    canEdit.value = props.panel?.canEdit !== false;
    loadDetail();
    if (canEdit.value) loadPublishInfo(id);
    loadMyHomeState();
  }
);

const handleUpdateSnapshot = () => {
  if (!props.panel?.id || snapshotting.value) return;
  snapshotRequested = true;
  snapshotTargetPanelId = String(props.panel.id); // 记录本次快照所属面板，落库前校验
  snapshotting.value = true;
  renderKey.value++;
};

/** 离屏渲染（含图表数据）完成后延迟一拍截图，保证 ECharts 动画结束 */
const handleRendered = async () => {
  if (!snapshotRequested) return;
  snapshotRequested = false;
  if (!props.panel?.id || String(props.panel.id) !== snapshotTargetPanelId) {
    snapshotting.value = false;
    return;
  }
  await new Promise(resolve => setTimeout(resolve, 800));
  try {
    const dataUrl = await rendererRef.value?.captureSnapshot();
    // 截图等待期间面板也可能切换，落库前再校验一次
    if (!props.panel?.id || String(props.panel.id) !== snapshotTargetPanelId) {
      return;
    }
    if (dataUrl) {
      await updatePanel(props.panel.id, { snapshot: dataUrl });
      snapshot.value = dataUrl;
      emit('updated');
      notifySuccess('快照已更新');
    } else {
      notifyWarning('快照生成失败，请重试');
    }
  } catch (e) {
    console.error(e);
    notifyError('快照生成失败：' + (e?.message || '未知错误'));
  } finally {
    snapshotting.value = false;
  }
};

// 全局首页设置保留在列表卡片"设为首页"作用域弹窗（管理员），状态由"首页驾驶舱"角标展示

const handleToggleDefault = async () => {
  if (!props.panel?.id || defaultSaving.value) return;
  const next = !isDefaultPanel.value;
  try {
    await ElMessageBox.confirm(
      next
        ? '设为系统内置后，个人/角色组/全局首页均未命中时，有权限的用户将默认进入该驾驶舱。是否继续？'
        : '取消后，依赖系统内置兜底的用户将回退到默认首页。是否继续？',
      next ? '设为系统内置' : '取消系统内置',
      { type: 'warning', confirmButtonText: next ? '设为系统内置' : '取消系统内置', cancelButtonText: '取消' }
    );
  } catch {
    return;
  }
  defaultSaving.value = true;
  try {
    if (next) {
      await setPanelDefault(props.panel.id);
    } else {
      await unsetPanelDefault(props.panel.id);
    }
    isDefaultPanel.value = next;
    notifySuccess(next ? '已设为系统内置' : '已取消系统内置');
    emit('updated');
  } catch (e) {
    console.error(e);
  } finally {
    defaultSaving.value = false;
  }
};

const handleExportTemplate = async () => {
  exporting.value = true;
  try {
    const blob = await exportPanelTemplate(props.panel.id);
    const url = window.URL.createObjectURL(new Blob([blob], { type: 'application/zip' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `${props.panel.name || '驾驶舱'}-模板.zip`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
    notifySuccess('模板压缩包已导出，可在【模板管理】页导入使用');
  } catch (e) {
    console.error(e);
    notifyError('模板导出失败');
  } finally {
    exporting.value = false;
  }
};

const handlePreview = () => {
  previewPanel.value = props.panel;
};

const handleToggleMyHome = async () => {
  if (!props.panel?.id || myHomeSetting.value) return;
  if (isMyHome.value && !myUserId.value) {
    notifyWarning('未获取到当前用户信息，无法解除');
    return;
  }
  myHomeSetting.value = true;
  try {
    if (isMyHome.value) {
      await deleteHomeScope('USER', myUserId.value);
      await loadMyHomeState();
      if (effectiveHomeId.value === String(props.panel.id)) {
        const label = homeSourceLabel(effectiveHomeSource.value);
        notifyWarning(`已取消我的首页；该驾驶舱同时是${label || '系统'}首页，首页展示保持不变`);
      } else {
        notifySuccess('已取消我的首页');
      }
    } else {
      await setPanelHomeScope(props.panel.id, { scopeType: 'USER' });
      await loadMyHomeState();
      notifySuccess(`已将「${props.panel.name || ''}」设为我的首页`);
    }
    emit('updated');
  } catch (e) {
    console.error(e);
  } finally {
    myHomeSetting.value = false;
  }
};

const handleDelete = async () => {
  try {
    await ElMessageBox.confirm(
      `确定删除大屏「${props.panel.name}」？删除后不可恢复。${props.panel.isHome === 1 ? '该大屏为首页驾驶舱，删除后系统首页将回退为系统内置驾驶舱。' : ''}`,
      '确认删除',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    );
  } catch {
    return;
  }
  deleting.value = true;
  try {
    await deletePanel(props.panel.id);
    notifySuccess('删除成功');
    visible.value = false;
    emit('deleted');
  } catch (e) {
    console.error(e);
  } finally {
    deleting.value = false;
  }
};

const handleEdit = () => {
  if (!ensurePermission('bi:panel:edit')) return;
  if (canEdit.value === false) {
    notifyWarning('仅驾驶舱创建者可编辑该驾驶舱');
    return;
  }
  router.push(`/bi/dashboard/editor/${props.panel.id}`);
};

defineExpose({ loadDetail });
</script>

<style scoped>
.detail-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.snapshot-stage {
  position: relative;
  height: 380px;
  border-radius: var(--ai-radius-md);
  overflow: hidden;
  background: var(--ai-canvas-bg-dark);
  display: flex;
  align-items: center;
  justify-content: center;
}
.snapshot-image {
  display: block;
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}
.snapshot-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}
.placeholder-text {
  color: var(--ai-text-secondary);
  font-size: var(--ai-font-size-md);
}
.status-tags {
  position: absolute;
  top: 10px;
  right: 10px;
  display: flex;
  gap: 6px;
}
.detail-actions {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 4px;
}
</style>
