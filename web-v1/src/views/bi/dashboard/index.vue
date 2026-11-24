<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：MouseEvent 卡片预览补键盘可达性、S2486/S3358/S3776；S6819 预览卡片移除 role="button"、S2486 catch 内 console.warn 实际处理异常-->
<!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB 搜索栏挂 filter-bar--form 统一间距体系（原吃 EP 内联默认 32px，与全站基线 16px 不一致；DSC-04 筛选栏间距统一）-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：卡片下拉命令（删除/取消发布/导出模板/设取首页/系统内置）补卡片局部 loading（opLoadingId），配合 api 层豁免全局遮罩-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 卡片空态占位图标与文字蓝色改绿色，对齐全站主色 -->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 主按钮/弹窗对齐全站绿色主色：挂 tm-list 作用域（本页保留自有卡片网格布局，不走 tm-page 外壳） -->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新建/编辑/发布/设为首页/系统内置/删除入口补 ensurePermission 守卫（无权限不允许打开弹窗/执行）-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-12 [MOD] by [GLM] CHB-->
<template>
  <div class="dashboard-container tm-list">
    <!-- 顶部操作栏 -->
    <div class="toolbar">
      <el-form @submit.prevent :inline="true" class="filter-bar--form">
        <el-form-item>
          <el-input
            v-model="keyword"
            placeholder="搜索驾驶舱..."
            clearable
            @keyup.enter="loadData"
            style="width: 220px"
          >
            <template #prefix
              ><el-icon><Search /></el-icon
            ></template>
          </el-input>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadData"
            ><el-icon><Search /></el-icon>搜索</el-button>
        </el-form-item>
        <el-form-item>
          <el-button @click="handleReset"><el-icon><RefreshLeft /></el-icon>重置</el-button>
        </el-form-item>
        <el-form-item>
          <!--AI-GEN:2026-10-20 [MOD] by [GLM] ZR（按创建时间/名称排序 + 方向）-->
          <el-select v-model="sortField" filterable aria-label="排序字段" style="width: 130px">
            <el-option label="创建时间" value="createTime" />
            <el-option label="修改时间" value="updateTime" />
            <el-option label="名称" value="name" />
          </el-select>
          <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（去掉 small，与搜索区控件同高）-->
          <!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB BTN-09 图标位置语义：方向箭头后置（文字右侧），与下拉框右箭头视觉一致-->
          <el-button @click="toggleSortDirection">
            {{ sortDirection === 1 ? '升序' : '降序' }}
            <el-icon style="margin-left: 4px"><ArrowUp v-if="sortDirection === 1" /><ArrowDown v-else /></el-icon>
          </el-button>
        </el-form-item>
      </el-form>
      <el-button type="primary" @click="handleCreate" v-if="hasPermission('bi:panel:add')">
        <el-icon><Plus /></el-icon>新建大屏
      </el-button>
    </div>

    <!-- 卡片网格 -->
    <div class="card-grid" v-loading="loading">
      <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 卡片操作进行中在该卡片上显示局部遮罩（下拉菜单项无法挂 :loading，就近落在触发卡片）-->
      <div class="card-item" v-for="item in sortedPanels" :key="item.id" v-loading="opLoadingId === String(item.id)">
        <div class="card-preview" role="button" tabindex="0" @click="handleShowDetail(item)" @keydown.enter="handleShowDetail(item)">
          <img v-if="item.snapshot" :src="item.snapshot" class="preview-image" alt="" />
          <div v-else class="preview-bg">
            <el-icon :size="48" color="var(--ai-color-primary)"><Monitor /></el-icon>
            <div class="preview-label">{{ item.name }}</div>
          </div>
          <div class="card-status">
            <el-tag :type="item.status === 'published' ? 'success' : 'info'" size="small">
              {{ item.status === 'published' ? '已发布' : '草稿' }}
            </el-tag>
            <!--AI-GEN:2026-10-20 [MOD] by [GLM] ZR（系统内置与首页使用中角标可并存）-->
            <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 首页角标标注来源：个人绑定之外（全局/角色组/角色/系统内置）明确提示，避免误以为是个人设置-->
            <el-tag v-if="currentHomeId === String(item.id)" size="small" type="success">{{
              currentHomeTagText
            }}</el-tag>
            <el-tag v-if="item.isDefault === 1" size="small" type="warning" style="margin-left: 6px">系统内置</el-tag>
          </div>
        </div>
        <div class="card-footer">
          <span class="card-name" :title="item.name">{{ item.name }}</span>
          <div class="card-actions">
            <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 编辑入口按后端 canEdit 收敛：非创建者/admin 不显示，
                避免点击后才报"仅驾驶舱创建者可执行该操作"（canEdit 缺省 undefined 时保持旧显隐，兼容发版时差）-->
            <el-button
              link
              type="primary"
              size="small"
              @click="handleEdit(item)"
              v-if="hasPermission('bi:panel:edit') && item.canEdit !== false"
            >
              <el-icon><Edit /></el-icon>
            </el-button>
            <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 眼睛预览改为打开全屏预览弹窗（真实渲染图表），不再进编辑器界面-->
            <el-button link type="success" size="small" @click="handlePreview(item)" v-if="item.status === 'published'">
              <el-icon><View /></el-icon>
            </el-button>
            <el-dropdown trigger="click" @command="cmd => handleCommand(cmd, item)">
              <el-button link size="small"
                ><el-icon><MoreFilled /></el-icon
              ></el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 已发布看板对任何可见用户开放"设为我的首页"（USER 作用域自助，后端绑本人免归属校验）-->
                  <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB "取消我的首页"按个人绑定（personalHomeId）判定，不再按实际生效首页判定：
                       个人绑定删掉后会降级命中全局/角色组首页（可能仍是同一大屏），按实际首页判定会导致按钮永远是「取消我的首页」且点击无效果-->
                  <el-dropdown-item
                    command="setMyHome"
                    v-if="item.status === 'published' && personalHomeId !== String(item.id)"
                    >设为我的首页</el-dropdown-item
                  >
                  <el-dropdown-item command="unsetMyHome" v-else-if="item.status === 'published' && myUserId"
                    >取消我的首页</el-dropdown-item
                  >
                  <el-dropdown-item
                    command="publish"
                    v-if="item.status !== 'published' && hasPermission('bi:panel:publish') && item.canEdit !== false"
                    >发布</el-dropdown-item
                  >
                  <el-dropdown-item
                    command="unpublish"
                    v-if="item.status === 'published' && hasPermission('bi:panel:publish') && item.canEdit !== false"
                    >取消发布</el-dropdown-item
                  >
                  <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（设为首页：全局/角色组/个人）-->
                  <el-dropdown-item
                    command="setHome"
                    v-if="item.status === 'published' && hasPermission('bi:panel:home-scope') && item.canEdit !== false"
                    divided
                    >设为首页</el-dropdown-item
                  >
                  <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（默认驾驶舱）-->
                  <el-dropdown-item
                    command="setDefault"
                    v-if="
                      item.status === 'published' &&
                      item.isDefault !== 1 &&
                      hasPermission('bi:panel:set-default') &&
                      item.canEdit !== false
                    "
                    >设为系统内置</el-dropdown-item
                  >
                  <el-dropdown-item
                    command="unsetDefault"
                    v-if="item.isDefault === 1 && hasPermission('bi:panel:set-default') && item.canEdit !== false"
                    >取消系统内置</el-dropdown-item
                  >
                  <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（导出模板）-->
                  <el-dropdown-item
                    command="exportTemplate"
                    v-if="hasPermission('bi:panel:export') && item.canEdit !== false"
                    >导出模板</el-dropdown-item
                  >
                  <el-dropdown-item
                    command="delete"
                    divided
                    v-if="item.isDefault !== 1 && hasPermission('bi:panel:delete') && item.canEdit !== false"
                  >
                    <span style="color: var(--el-color-danger)">删除</span>
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
      </div>

      <el-empty v-if="!loading && panels.length === 0" description="暂无大屏，点击新建开始" />
    </div>

    <!-- 新建弹窗 -->
    <el-dialog v-model="createVisible" title="新建驾驶舱" width="420px" :close-on-click-modal="false">
      <!--AI-GEN:2026-11-13 [FIX] by [GLM] CHB label 宽度 80→100px："驾驶舱名称"五字+冒号超出后换行-->
      <el-form @submit.prevent :model="createForm" label-width="100px">
        <el-form-item label="驾驶舱名称" required>
          <el-input v-model="createForm.name" :placeholder="'如 ' + defaultCreateName" maxlength="50" />
        </el-form-item>
        <!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（创建方式：空白画布/从模板创建，默认命名 驾驶舱_年月日）-->
        <el-form-item label="创建方式">
          <el-radio-group v-model="createMode">
            <el-radio value="blank">空白画布</el-radio>
            <el-radio value="template">通过模板创建</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createMode === 'template'" label="选择模板" required>
          <el-select
            v-model="createTemplateId"
            filterable
            placeholder="选择模板（以模板新增副本，不影响源模板）"
            style="width: 100%"
          >
            <el-option v-for="t in createTemplateOptions" :key="t.id" :label="t.name" :value="String(t.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="画布尺寸">
          <el-select v-model="createForm.size" style="width: 100%">
            <el-option label="1920 × 1080 (推荐)" value="1920x1080" />
            <el-option label="1280 × 720" value="1280x720" />
            <el-option label="2560 × 1440" value="2560x1440" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="submitCreate" :loading="creating">创建</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（发布弹窗抽取为共享组件，设计器复用）-->
    <PublishScopeDialog
      v-model="publishVisible"
      :panel-id="publishingPanel?.id ? String(publishingPanel.id) : ''"
      :current-scope="publishingPanel?.publishScope || 'ALL'"
      @published="onPanelPublished"
    />

    <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（设为首页：选择作用域）-->
    <el-dialog v-model="homeVisible" title="设为首页驾驶舱" width="520px" :close-on-click-modal="false">
      <el-form @submit.prevent label-width="100px">
        <el-form-item label="生效范围">
          <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（首页作用域增加角色级）-->
          <el-radio-group v-model="homeForm.scopeType">
            <el-radio value="GLOBAL">全局</el-radio>
            <el-radio value="ROLE_GROUP">角色组</el-radio>
            <el-radio value="ROLE">角色</el-radio>
            <el-radio value="USER">仅自己</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="homeForm.scopeType === 'ROLE_GROUP'" label="选择角色组" required>
          <el-select v-model="homeForm.scopeId" filterable placeholder="请选择角色组" style="width: 100%">
            <el-option v-for="g in roleGroupOptions" :key="g.id" :label="g.groupName" :value="String(g.id)" />
          </el-select>
          <div class="form-tip">该角色组内用户登录后首页展示此驾驶舱（个人设置优先于角色组）</div>
        </el-form-item>
        <el-form-item v-if="homeForm.scopeType === 'ROLE'" label="选择角色" required>
          <el-select v-model="homeForm.scopeId" filterable placeholder="请选择角色" style="width: 100%">
            <el-option
              v-for="r in roleOptions"
              :key="r.id"
              :label="r.roleName || r.name || String(r.id)"
              :value="String(r.id)"
            />
          </el-select>
          <div class="form-tip">该角色下用户登录后首页展示此驾驶舱（个人、角色组设置优先于角色）</div>
        </el-form-item>
        <el-form-item v-else-if="homeForm.scopeType === 'USER'">
          <el-alert title="仅当前登录账号的首页展示此驾驶舱" type="info" :closable="false" show-icon />
        </el-form-item>
        <el-form-item v-else>
          <el-alert title="所有用户的首页都展示此大屏（覆盖原有全局首页）" type="warning" :closable="false" show-icon />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="homeVisible = false">取消</el-button>
        <el-button type="primary" :loading="homeSaving" @click="submitHomeScope">确认设置</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（大屏详情弹窗）-->
    <PanelDetailDialog
      :panel="detailPanel"
      @update:panel="detailPanel = $event"
      @updated="handleDetailUpdated"
      @deleted="handleDetailDeleted"
    />

    <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 大屏全屏预览弹窗（眼睛/详情弹窗预览共用，不进编辑器）-->
    <PanelPreviewDialog :panel="previewPanel" @update:panel="previewPanel = $event" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  getPanelTree,
  savePanel,
  deletePanel,
  unpublishPanel,
  setPanelHomeScope,
  exportPanelTemplate,
  getTemplateList,
  useTemplate,
  getHomePanel,
  setPanelDefault,
  unsetPanelDefault,
  deleteHomeScope
} from '@/api/bi';
//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（大屏详情弹窗：点击卡片快照预览，不进编辑器）
import PanelDetailDialog from './components/PanelDetailDialog.vue';
import PublishScopeDialog from './components/PublishScopeDialog.vue'; //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 大屏全屏预览弹窗（眼睛入口，不进编辑器）
import PanelPreviewDialog from './components/PanelPreviewDialog.vue';
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（设为首页）
import { getRoleGroupList } from '@/api/roleGroup';
import { getRoleList } from '@/api/role'; //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
import { hasPermission, ensurePermission } from '@/utils/permission';
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 取消我的首页需要当前用户 ID（USER 作用域仅本人可解除）
import { useUserStore } from '@/store/user';
import { ArrowUp, ArrowDown } from '@element-plus/icons-vue'; //@AI-GEN:2026-11-16 [MOD] by [GLM] CHB 排序方向按钮统一 EP 图标

const userStore = useUserStore();
const myUserId = computed(() => userStore.userInfo?.id ?? null);

const router = useRouter();
const loading = ref(false);
const keyword = ref('');
const panels = ref([]);
const sortField = ref('createTime');
//@AI-GEN:2026-10-20 [MOD] by [GLM] ZR（排序方向可切换，支持名称排序）
const sortDirection = ref(-1);
const toggleSortDirection = () => {
  sortDirection.value = -sortDirection.value;
};
const sortedPanels = computed(() => {
  const direction = sortDirection.value;
  const timestamp = value => {
    if (value === null || value === undefined || value === '') return null;
    if (Array.isArray(value)) {
      const [year, month = 1, day = 1, hour = 0, minute = 0, second = 0, millisecond = 0] = value;
      const parsed = new Date(year, month - 1, day, hour, minute, second, millisecond).getTime();
      return Number.isFinite(parsed) ? parsed : null;
    }
    const normalized = typeof value === 'string' && !value.includes('T') ? value.replace(' ', 'T') : value;
    const parsed = new Date(normalized).getTime();
    return Number.isFinite(parsed) ? parsed : null;
  };
  return [...panels.value].sort((left, right) => {
    const leftTime = timestamp(left[sortField.value]);
    const rightTime = timestamp(right[sortField.value]);
    if (leftTime === null && rightTime !== null) return 1;
    if (leftTime !== null && rightTime === null) return -1;
    if (leftTime !== rightTime) return (leftTime - rightTime) * direction;
    // 名称排序分支（AI-GEN:2026-10-20 [MOD] by [GLM] ZR）
    if (sortField.value === 'name') {
      const cmp = String(left.name ?? '').localeCompare(String(right.name ?? ''), 'zh-Hans-CN');
      return cmp * sortDirection.value;
    }
    return String(left.id ?? '').localeCompare(String(right.id ?? ''), undefined, { numeric: true });
  });
});
const createVisible = ref(false);
const creating = ref(false);
const createForm = reactive({ name: '', size: '1920x1080' });
const publishVisible = ref(false);
const publishingPanel = ref(null);
//@AI-GEN:2026-11-17 [NEW] by [GLM] CHB PRG-08 卡片下拉命令进行中的局部 loading（值为操作中的卡片 id）
const opLoadingId = ref('');
//@AI-GEN:2026-10-15 [MOD] by [GLM] ZR（发布范围角色/角色组）

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（设为首页状态）
const homeVisible = ref(false);
const homeSaving = ref(false);
const homePanel = ref(null);
const homeForm = reactive({ scopeType: 'GLOBAL', scopeId: null });
const roleGroupOptions = ref([]);
const roleOptions = ref([]); //@AI-GEN:2026-11-05 [FIX] by [GLM] ZR 设为首页对话框角色下拉缺声明（模板/加载逻辑引用 roleOptions 报 ReferenceError），补齐
//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（详情弹窗状态）
const detailPanel = ref(null);
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 全屏预览弹窗状态（眼睛/详情弹窗预览共用）
const previewPanel = ref(null);

const handleShowDetail = item => {
  detailPanel.value = item;
};

const handleDetailUpdated = () => {
  loadData();
  loadCurrentHomeId(); //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 详情弹窗内可改"我的首页"，同步首页角标
};

const handleDetailDeleted = () => {
  detailPanel.value = null;
  loadData();
};

//@AI-GEN:2026-11-10 [DEL] by [GLM] ZR（移除 checkPendingLinkageFilter 中转：其按 {filters,timestamp} 解构与 Editor 写入的裸数组格式断裂，
// 且挪入 window.__pendingLinkageFilters 后无人消费；跨面板联动改由 Editor.loadPanel / ViewPanel.loadByLink 直接消费 sessionStorage，
// 见 utils/biLinkageFilter.js）

onMounted(() => {
  loadData();
  loadCurrentHomeId();
});

//@AI-GEN:2026-10-20 [NEW] by [GLM] ZR（首页使用中角标：当前用户实际首页）
//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 同时记录生效首页来源与个人绑定：角标显示来源，菜单按个人绑定判定
const currentHomeId = ref('');
const currentHomeSource = ref('');
const personalHomeId = ref('');
async function loadCurrentHomeId() {
  try {
    const res = await getHomePanel();
    currentHomeId.value = res.data && res.data.id ? String(res.data.id) : '';
    currentHomeSource.value = res.data && res.data.homeSource ? res.data.homeSource : '';
    personalHomeId.value = res.data && res.data.personalHomeId ? String(res.data.personalHomeId) : '';
  } catch (e) {
    console.warn('[bi-dashboard] 首页绑定查询失败', e);
    // 首页绑定查询失败按无首页降级（request 拦截器已统一提示），不阻塞看板列表加载
    currentHomeId.value = '';
    currentHomeSource.value = '';
    personalHomeId.value = '';
  }
}
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 首页来源中文标签（USER 不标注，即"我的首页"）
const HOME_SOURCE_LABELS = { GLOBAL: '全局', ROLE_GROUP: '角色组', ROLE: '角色', DEFAULT: '系统内置' };
const homeSourceLabel = source => HOME_SOURCE_LABELS[source] || '';
const currentHomeTagText = computed(() => {
  const label = currentHomeSource.value === 'USER' ? '' : homeSourceLabel(currentHomeSource.value);
  return label ? `首页使用中（${label}）` : '首页使用中';
});

const loadData = async () => {
  loading.value = true;
  try {
    const res = await getPanelTree(keyword.value);
    // 扁平化树为列表（只显示 panel 类型）
    panels.value = flattenPanels(res.data || []);
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
};

/** 重置：清空搜索关键字并重新加载 */
const handleReset = () => {
  keyword.value = '';
  loadData();
};

const flattenPanels = tree => {
  const result = [];
  for (const node of tree) {
    if (node.nodeType === 'panel') {
      result.push(node);
    }
    if (node.children && node.children.length > 0) {
      result.push(...flattenPanels(node.children));
    }
  }
  return result;
};

// ── 新建弹窗：创建方式/默认命名/模板（AI-GEN:2026-10-20 [NEW] by [GLM] ZR）──
const createMode = ref('blank');
const createTemplateId = ref('');
const createTemplateOptions = ref([]);
function defaultCockpitName() {
  const d = new Date();
  const yy = String(d.getFullYear()).slice(2);
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  return `驾驶舱_${yy}${mm}${dd}`;
}
const handleCreate = async () => {
  if (!ensurePermission('bi:panel:add')) return;
  createForm.name = defaultCockpitName(); // 默认命名 驾驶舱_年月日
  createForm.size = '1920x1080';
  createMode.value = 'blank';
  createTemplateId.value = '';
  createTemplateOptions.value = [];
  try {
    const res = await getTemplateList();
    createTemplateOptions.value = res.data || [];
  } catch (e) {
    console.error(e);
  }
  createVisible.value = true;
};

const createBlankSnapshot = (width, height) => {
  const canvas = document.createElement('canvas');
  canvas.width = Math.min(480, Math.max(1, width));
  canvas.height = Math.max(1, Math.round((canvas.width * height) / width));
  const context = canvas.getContext('2d');
  context.fillStyle = '#131e3a';
  context.fillRect(0, 0, canvas.width, canvas.height);
  return canvas.toDataURL('image/jpeg', 0.72);
};

const submitCreate = async () => {
  if (!createForm.name.trim()) {
    return ElMessage.warning('请输入大屏名称');
  }
  // 从模板创建：以模板新增副本（不影响源模板），成功后进编辑器
  //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
  if (createMode.value === 'template') {
    if (!createTemplateId.value) {
      return ElMessage.warning('请选择模板');
    }
    creating.value = true;
    try {
      const res = await useTemplate(createTemplateId.value, { panelName: createForm.name });
      ElMessage.success('已从模板创建，正在打开编辑器');
      createVisible.value = false;
      loadData();
      if (res.data?.id) {
        router.push(`/bi/dashboard/editor/${res.data.id}`);
      }
      return;
    } catch (e) {
      console.error(e);
      return;
    } finally {
      creating.value = false;
    }
  }
  creating.value = true;
  try {
    const [w, h] = createForm.size.split('x').map(Number);
    await savePanel({
      name: createForm.name,
      nodeType: 'panel',
      panelStyle: JSON.stringify({ width: w, height: h, backgroundColor: '#131e3a', theme: 'dark' }),
      snapshot: createBlankSnapshot(w, h)
    });
    ElMessage.success('创建成功');
    createVisible.value = false;
    loadData();
  } catch (e) {
    console.error(e);
  } finally {
    creating.value = false;
  }
};

const handleEdit = item => {
  if (!ensurePermission('bi:panel:edit')) return;
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 非创建者（canEdit=false）不进编辑器，前置提示代替后端 403
  if (item?.canEdit === false) {
    ElMessage.warning('仅驾驶舱创建者可编辑该驾驶舱');
    return;
  }
  router.push(`/bi/dashboard/editor/${item.id}`);
};

//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 眼睛预览改为打开全屏预览弹窗（原实现进编辑器 ?preview=1，构成"非创建者也进编辑界面"的第二条通路）
const handlePreview = item => {
  previewPanel.value = item;
};

const openPublishDialog = item => {
  if (!ensurePermission('bi:panel:publish')) return;
  publishingPanel.value = item;
  publishVisible.value = true;
};

//AI-GEN:2026-10-30 [NEW] by [GLM] ZR 成功提示由父级统一弹出（子组件已去掉提示，避免与设计器 onPublished 重复两条）
const onPanelPublished = () => {
  loadData();
  ElMessage.success('发布成功');
};

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（提交首页作用域设置）
const submitHomeScope = async () => {
  if (!homePanel.value) return;
  if (homeForm.scopeType === 'ROLE_GROUP' && !homeForm.scopeId) {
    ElMessage.warning('请选择角色组');
    return;
  }
  if (homeForm.scopeType === 'ROLE' && !homeForm.scopeId) {
    ElMessage.warning('请选择角色');
    return;
  }
  homeSaving.value = true;
  try {
    await setPanelHomeScope(homePanel.value.id, {
      scopeType: homeForm.scopeType,
      // 后端对 ROLE 与 ROLE_GROUP 均强校验 scopeId，缺一不可
      scopeId: homeForm.scopeType === 'ROLE_GROUP' || homeForm.scopeType === 'ROLE' ? homeForm.scopeId : undefined
    });
    // 作用域标签映射（原嵌套三元提取为映射表，Sonar S3358）
    const HOME_SCOPE_LABELS = { GLOBAL: '全局', ROLE_GROUP: '角色组', ROLE: '角色' };
    const label = HOME_SCOPE_LABELS[homeForm.scopeType] || '个人';
    ElMessage.success(`已设为${label}首页驾驶舱`);
    homeVisible.value = false;
  } catch (e) {
    console.error(e);
  } finally {
    homeSaving.value = false;
  }
};

// @AI-GEN:2026-11-18 [FIX] Sonar S3776 handleCommand 认知复杂度超限：各命令拆为独立处理器（行为不变）
// @AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 下拉命令执行期间在触发卡片上显示局部 loading（确认框关闭后置位、finally 复位）
const runWithCardLoading = async (item, fn) => {
  opLoadingId.value = String(item.id);
  try {
    await fn();
  } finally {
    opLoadingId.value = '';
  }
};

/** 删除大屏：确认 → 删除 → 刷新列表 */
const commandDelete = async item => {
  if (!ensurePermission('bi:panel:delete')) return;
  try {
    await ElMessageBox.confirm(`确定删除大屏「${item.name}」？删除后不可恢复。`, '确认删除', { type: 'warning' });
  } catch (e) {
    if (e !== 'cancel') console.error(e);
    return;
  }
  try {
    await runWithCardLoading(item, async () => {
      await deletePanel(item.id);
      ElMessage.success('删除成功');
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

/** 导出大屏为模板 zip //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR */
const commandExportTemplate = async item => {
  try {
    await runWithCardLoading(item, async () => {
      const blob = await exportPanelTemplate(item.id);
      const url = window.URL.createObjectURL(new Blob([blob], { type: 'application/zip' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = `${item.name}-模板.zip`;
      link.click();
      window.URL.revokeObjectURL(url);
      ElMessage.success('模板已导出');
    });
  } catch (e) {
    console.error(e);
    ElMessage.error('导出失败');
  }
};

/** 打开设为首页弹窗（含角色组/角色选项懒加载）//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR */
const commandSetHome = async item => {
  if (!ensurePermission('bi:panel:home-scope')) return;
  homePanel.value = item;
  homeForm.scopeType = 'GLOBAL';
  homeForm.scopeId = null;
  homeVisible.value = true;
  if (roleGroupOptions.value.length === 0) {
    try {
      const res = await getRoleGroupList();
      roleGroupOptions.value = res.data || [];
    } catch (e) {
      console.error(e);
    }
  }
  // 角色级首页需要角色选项（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）
  if (roleOptions.value.length === 0) {
    try {
      const res = await getRoleList();
      roleOptions.value = (res.data || []).filter(r => r.status === 1 || r.status === undefined);
    } catch (e) {
      console.error(e);
    }
  }
};

/** 取消发布 */
const commandUnpublish = async item => {
  if (!ensurePermission('bi:panel:publish')) return;
  try {
    await runWithCardLoading(item, async () => {
      await unpublishPanel(item.id);
      ElMessage.success('已取消发布');
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

/** 自助设为我的首页（USER 作用域绑本人）//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB */
const commandSetMyHome = async item => {
  try {
    await runWithCardLoading(item, async () => {
      await setPanelHomeScope(item.id, { scopeType: 'USER' });
      ElMessage.success(`已将「${item.name}」设为我的首页`);
      loadCurrentHomeId();
    });
  } catch (e) {
    console.error(e);
  }
};

/** 解除本人 USER 作用域首页绑定 //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB */
const commandUnsetMyHome = async item => {
  try {
    await runWithCardLoading(item, async () => {
      await deleteHomeScope('USER', myUserId.value);
      await loadCurrentHomeId();
      if (currentHomeId.value === String(item.id)) {
        const label = homeSourceLabel(currentHomeSource.value);
        ElMessage.warning(`已取消我的首页；该驾驶舱同时是${label || '系统'}首页，首页展示保持不变`);
      } else {
        ElMessage.success('已取消我的首页');
      }
    });
  } catch (e) {
    console.error(e);
  }
};

/** 设为系统内置默认 //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
const commandSetDefault = async item => {
  if (!ensurePermission('bi:panel:set-default')) return;
  try {
    await runWithCardLoading(item, async () => {
      await setPanelDefault(item.id);
      ElMessage.success(`已将「${item.name}」设为系统内置`);
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

/** 取消系统内置默认 */
const commandUnsetDefault = async item => {
  if (!ensurePermission('bi:panel:set-default')) return;
  try {
    await runWithCardLoading(item, async () => {
      await unsetPanelDefault(item.id);
      ElMessage.success('已取消系统内置');
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

const handleCommand = async (cmd, item) => {
  const commandMap = {
    delete: commandDelete,
    exportTemplate: commandExportTemplate,
    setHome: commandSetHome,
    publish: openPublishDialog,
    unpublish: commandUnpublish,
    setMyHome: commandSetMyHome,
    unsetMyHome: commandUnsetMyHome,
    setDefault: commandSetDefault,
    unsetDefault: commandUnsetDefault
  };
  const handler = commandMap[cmd];
  if (handler) await handler(item);
};
</script>

<style scoped>
.dashboard-container {
  padding: 16px;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 16px;
  min-height: 200px;
}
.card-item {
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  overflow: hidden;
  cursor: pointer;
  transition: box-shadow 0.2s;
}
.card-item:hover {
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
}
.card-preview {
  position: relative;
  height: 160px;
  overflow: hidden;
  background: #1a1a2e;
}
.preview-image {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.preview-bg {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: var(--ai-color-primary);
}
.preview-label {
  margin-top: 8px;
  font-size: 13px;
  color: var(--ai-text-secondary);
}
.card-status {
  position: absolute;
  top: 8px;
  right: 8px;
}
.card-footer {
  padding: 10px 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: var(--ai-bg-card);
}
.card-name {
  font-size: 14px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 140px;
}
.card-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
</style>
