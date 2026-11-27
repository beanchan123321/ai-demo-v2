<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S2486 忽略异常补注释、S7762 node.remove；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：详情弹窗「删除」按钮补 :loading（deleting），配合 api 层豁免全局遮罩-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：空 panelId 分支复位 publishInfoLoading（seq 已递增，在途请求 finally 会被跳过会卡加载态）-->
<!--//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（外观：动作按钮 success→primary 跟随皮肤）-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 快照空态占位图标蓝色改绿色，对齐全站主色-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 详情弹窗写操作按后端 canEdit 收敛（非创建者/admin 仅保留预览+设为我的首页）；
    预览改走全屏预览弹窗不再进编辑器；新增已发布看板"设为我的首页"（USER 作用域自助）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 详情弹窗「编辑」按钮补 bi:panel:edit 门控（原无 v-if，构成第二条进设计器的未守卫通路）-->
<!--AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR - 详情弹窗补齐设为/取消系统内置（默认驾驶舱）-->
<!--AI-GEN:2026-10-28 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-12 [NEW] by [GLM] ZR-->
<template>
  <el-dialog
    v-model="visible"
    :title="`驾驶舱详情 - ${panel?.name || ''}`"
    width="860px"
    :close-on-click-modal="false"
    destroy-on-close
    class="panel-detail-dialog"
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
          <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 我的首页角标（当前登录用户的个人首页）-->
          <el-tag v-if="isMyHome" type="success" size="small">我的首页</el-tag>
          <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 继承首页角标：实际首页来自角色组/角色/系统内置（全局已由「首页驾驶舱」角标表达）-->
          <el-tag v-if="inheritedHomeTagText" type="warning" size="small">{{ inheritedHomeTagText }}</el-tag>
          <!--AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱：详情弹窗展示系统内置状态）-->
          <el-tag v-if="isDefaultPanel" type="primary" size="small">系统内置</el-tag>
        </div>
      </div>

      <!-- 元信息 -->
      <el-descriptions :column="3" size="small" border class="detail-meta">
        <el-descriptions-item label="画布尺寸">{{ canvasSizeText }}</el-descriptions-item>
        <el-descriptions-item label="图表数量">{{ chartCount }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ panel?.updateTime || '-' }}</el-descriptions-item>
        <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（查看发布范围）-->
        <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 发布范围属大屏属主信息（publish-info 端点对非创建者 403），仅创建者可见-->
        <el-descriptions-item v-if="canEdit" label="发布范围" :span="3">
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（发布范围查询局部 loading 绑发布信息区容器）-->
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
        <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 首页按钮合并为一个：个人首页自助切换（设为我的首页/取消我的首页）；
            全局首页状态由"首页驾驶舱"角标展示，设置入口保留在列表卡片"设为首页"作用域弹窗（管理员）-->
        <el-button
          :type="isMyHome ? 'default' : 'success'"
          :loading="myHomeSetting"
          @click="handleToggleMyHome"
          v-if="panelStatus === 'published'"
        >
          <el-icon><HomeFilled /></el-icon>{{ isMyHome ? '取消我的首页' : '设为我的首页' }}
        </el-button>
        <!--AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱：详情弹窗补齐设为/取消系统内置入口）-->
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

    <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 预览改走全屏预览弹窗（真实渲染，不进编辑器界面）-->
    <PanelPreviewDialog :panel="previewPanel" @update:panel="previewPanel = $event" />
  </el-dialog>
</template>

<script setup>
// ── 发布范围（AI-GEN:2026-10-15 [NEW] by [GLM] ZR）──
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 面板切换异步竞态：请求序号守卫，响应落地前校验 seq 仍最新，否则丢弃（旧面板快照/详情不得错写新面板）
const publishInfo = ref(null);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（发布范围查询局部 loading）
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
import { hasPermission, ensurePermission } from '@/utils/permission';
import { ElMessage, ElMessageBox } from 'element-plus';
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
} from '@/api/bi'; //@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱）; //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 首页按钮合并：设/解我的首页自助
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 解除我的首页需要当前用户 ID（USER 作用域仅本人可解除）
import { useUserStore } from '@/store/user';
import PanelCanvasRenderer from './PanelCanvasRenderer.vue';
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 预览入口改走全屏预览弹窗（不进编辑器）
import PanelPreviewDialog from './PanelPreviewDialog.vue';

const userStore = useUserStore();
const myUserId = computed(() => userStore.userInfo?.id ?? null);

const props = defineProps({
  /** 列表卡片数据（含 id/name/snapshot/status/isHome） */
  panel: { type: Object, default: null }
});
const emit = defineEmits(['update:panel', 'updated', 'deleted']); //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR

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
//@AI-GEN:2026-11-17 [NEW] by [GLM] CHB PRG-08 删除按钮 loading（确认框关闭后置位）
const deleting = ref(false);
//@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱：本地维护系统内置状态，避免父级列表未刷新时按钮滞后）
const defaultSaving = ref(false);
const isDefaultPanel = ref(false);
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 当前操作人是否可编辑（后端 /detail 回传 canEdit，列表行值兜底）；
// 非创建者/admin 时隐藏全部写操作按钮，仅保留预览与"设为我的首页"
const canEdit = ref(true);
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 我的首页状态与提交 loading
//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB isMyHome 改按 personalHomeId（个人绑定）判定；另记实际生效首页来源用于角标/提示
const isMyHome = ref(false);
const effectiveHomeId = ref('');
const effectiveHomeSource = ref('');
const myHomeSetting = ref(false);
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 全屏预览弹窗状态
const previewPanel = ref(null);
const snapshot = ref('');
const renderPanel = ref(null);
const renderKey = ref(0);
const rendererRef = ref(null);
let snapshotRequested = false;
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 快照目标面板锚定：截图落库前校验面板未切换，防止快照写错面板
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

// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 详情请求序号守卫：快速切换面板时旧响应不得覆盖新面板的快照/渲染数据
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
    isDefaultPanel.value = res.data?.isDefault === 1; //@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱）
    //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 以详情接口回传的 canEdit 为准刷新写按钮显隐
    canEdit.value = res.data?.canEdit !== false;
  } catch (e) {
    if (seq !== detailSeq) return; // 过期请求的失败不弹错、不清理新面板的 loading
    console.error(e);
    ElMessage.error('加载驾驶舱详情失败');
  } finally {
    if (seq === detailSeq) loading.value = false;
  }
};

//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 加载当前登录用户的首页驾驶舱，标记"我的首页"角标
//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 个人绑定（personalHomeId）才算"我的首页"：解除个人绑定后会降级命中全局/角色组首页，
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
    isDefaultPanel.value = props.panel?.isDefault === 1; //@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR（默认驾驶舱）
    canEdit.value = props.panel?.canEdit !== false; //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 列表行 canEdit 先行兜底，详情返回后再校正
    loadDetail();
    //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 发布范围属属主信息（publish-info 对非创建者 403），非可编辑用户不再请求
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
  // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 面板中途切换/弹窗关闭：放弃本次截图，绝不把当前画布快照写到另一个面板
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
      ElMessage.success('快照已更新');
    } else {
      ElMessage.warning('快照生成失败，请重试');
    }
  } catch (e) {
    console.error(e);
    ElMessage.error('快照生成失败：' + (e?.message || '未知错误'));
  } finally {
    snapshotting.value = false;
  }
};

//@AI-GEN:2026-11-13 [DEL] by [GLM] CHB 原全局首页直设入口（handleSetHome/setPanelHome）随首页按钮合并移除，
// 全局首页设置保留在列表卡片"设为首页"作用域弹窗（管理员），状态由"首页驾驶舱"角标展示

/**
 * 设为/取消系统内置（默认驾驶舱）：全表唯一，后端要求大屏已发布。
 * @AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR
 */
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
    ElMessage.success(next ? '已设为系统内置' : '已取消系统内置');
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
    ElMessage.success('模板压缩包已导出，可在【模板管理】页导入使用');
  } catch (e) {
    console.error(e);
    ElMessage.error('模板导出失败');
  } finally {
    exporting.value = false;
  }
};

const handlePreview = () => {
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 预览改走全屏预览弹窗（原实现新开 tab 进编辑器 ?preview=1）
  previewPanel.value = props.panel;
};

/**
 * 我的首页切换（合并原"设为我的首页/已是首页"两按钮）：
 * 未设 → 设为我的首页（USER 作用域绑当前登录用户，后端对自助场景免大屏归属校验）；
 * 已是 → 取消我的首页（USER 绑定仅本人可解除）。设/解后按 getHomePanel 解析结果校正状态
 * （首页可能经角色组/全局命中，解绑后以真实解析为准）。
 * //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 已发布看板任何可见用户可用
 * //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 解除后若实际首页仍解析为本大屏（继承全局/角色组/角色/系统内置），
 * 提示"展示不变"而不是笼统报成功，避免用户误以为操作未生效
 */
const handleToggleMyHome = async () => {
  if (!props.panel?.id || myHomeSetting.value) return;
  if (isMyHome.value && !myUserId.value) {
    ElMessage.warning('未获取到当前用户信息，无法解除');
    return;
  }
  myHomeSetting.value = true;
  try {
    if (isMyHome.value) {
      await deleteHomeScope('USER', myUserId.value);
      await loadMyHomeState();
      if (effectiveHomeId.value === String(props.panel.id)) {
        const label = homeSourceLabel(effectiveHomeSource.value);
        ElMessage.warning(`已取消我的首页；该驾驶舱同时是${label || '系统'}首页，首页展示保持不变`);
      } else {
        ElMessage.success('已取消我的首页');
      }
    } else {
      await setPanelHomeScope(props.panel.id, { scopeType: 'USER' });
      await loadMyHomeState();
      ElMessage.success(`已将「${props.panel.name || ''}」设为我的首页`);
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
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 确认框关闭后按钮转圈，配合 api 层豁免全局遮罩
  deleting.value = true;
  try {
    await deletePanel(props.panel.id);
    ElMessage.success('删除成功');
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
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 非创建者（canEdit=false）不进编辑器，前置提示代替后端 403
  if (canEdit.value === false) {
    ElMessage.warning('仅驾驶舱创建者可编辑该驾驶舱');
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
  border-radius: 8px;
  overflow: hidden;
  background: #131e3a;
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
  color: #909399;
  font-size: 13px;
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
