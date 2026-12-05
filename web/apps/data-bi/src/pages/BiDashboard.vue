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
          
          <el-select v-model="sortField" filterable aria-label="排序字段" style="width: 130px">
            <el-option label="创建时间" value="createTime" />
            <el-option label="修改时间" value="updateTime" />
            <el-option label="名称" value="name" />
          </el-select>
          
          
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
            
            
            <el-tag v-if="currentHomeId === String(item.id)" size="small" type="success">{{
              currentHomeTagText
            }}</el-tag>
            <el-tag v-if="item.isDefault === 1" size="small" type="warning" style="margin-left: 6px">系统内置</el-tag>
          </div>
        </div>
        <div class="card-footer">
          <span class="card-name" :title="item.name">{{ item.name }}</span>
          <div class="card-actions">
            
            <el-button
              link
              type="primary"
              size="small"
              @click="handleEdit(item)"
              v-if="hasPermission('bi:panel:edit') && item.canEdit !== false"
            >
              <el-icon><Edit /></el-icon>
            </el-button>
            
            <el-button link type="success" size="small" @click="handlePreview(item)" v-if="item.status === 'published'">
              <el-icon><View /></el-icon>
            </el-button>
            <el-dropdown trigger="click" @command="cmd => handleCommand(cmd, item)">
              <el-button link size="small"
                ><el-icon><MoreFilled /></el-icon
              ></el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  
                  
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
                  
                  <el-dropdown-item
                    command="setHome"
                    v-if="item.status === 'published' && hasPermission('bi:panel:home-scope') && item.canEdit !== false"
                    divided
                    >设为首页</el-dropdown-item
                  >
                  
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
    <el-drawer v-model="createVisible" title="新建驾驶舱" size="min(92vw, 420px)" :close-on-click-modal="false" class="ai-drawer">
      
      <el-form @submit.prevent :model="createForm" label-width="100px">
        <el-form-item label="驾驶舱名称" required>
          <el-input v-model="createForm.name" :placeholder="'如 ' + defaultCreateName" maxlength="50" />
        </el-form-item>
        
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
    </el-drawer>

    
    <PublishScopeDialog
      v-model="publishVisible"
      :panel-id="publishingPanel?.id ? String(publishingPanel.id) : ''"
      :current-scope="publishingPanel?.publishScope || 'ALL'"
      @published="onPanelPublished"
    />

    
    <el-drawer v-model="homeVisible" title="设为首页驾驶舱" size="min(92vw, 520px)" :close-on-click-modal="false" class="ai-drawer">
      <el-form @submit.prevent label-width="100px">
        <el-form-item label="生效范围">
          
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
    </el-drawer>

    
    <PanelDetailDialog
      :panel="detailPanel"
      @update:panel="detailPanel = $event"
      @updated="handleDetailUpdated"
      @deleted="handleDetailDeleted"
    />

    
    <PanelPreviewDialog :panel="previewPanel" @update:panel="previewPanel = $event" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, watch } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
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
} from '@web/shared/src/api/bi';
import { biCanvasTheme } from '@web/shared/src/components/dashboard/biCanvasTheme';
import PanelDetailDialog from '@web/shared/src/components/dashboard/PanelDetailDialog.vue';
import PublishScopeDialog from '@web/shared/src/components/dashboard/PublishScopeDialog.vue';
import PanelPreviewDialog from '@web/shared/src/components/dashboard/PanelPreviewDialog.vue';
import { getRoleGroupList } from '@web/shared/src/api/roleGroup';
import { getRoleList } from '@web/shared/src/api/role';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { useUserStore } from '@web/shared/src/store/user';
import { ArrowUp, ArrowDown } from '@element-plus/icons-vue';

const userStore = useUserStore();
const myUserId = computed(() => userStore.userInfo?.id ?? null);

const router = useRouter();
const loading = ref(false);
const keyword = ref('');
const panels = ref([]);
const sortField = ref('createTime');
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
    // 名称排序分支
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
const opLoadingId = ref('');

const homeVisible = ref(false);
const homeSaving = ref(false);
const homePanel = ref(null);
const homeForm = reactive({ scopeType: 'GLOBAL', scopeId: null });
const roleGroupOptions = ref([]);
const roleOptions = ref([]);
const detailPanel = ref(null);
const previewPanel = ref(null);

const handleShowDetail = item => {
  detailPanel.value = item;
};

const handleDetailUpdated = () => {
  loadData();
  loadCurrentHomeId();
};

const handleDetailDeleted = () => {
  detailPanel.value = null;
  loadData();
};

// 且挪入 window.__pendingLinkageFilters 后无人消费；跨面板联动改由 Editor.loadPanel / ViewPanel.loadByLink 直接消费 sessionStorage，
// 见 utils/biLinkageFilter.js）

onMounted(() => {
  loadData();
  loadCurrentHomeId();
});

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

// ── 新建弹窗：创建方式/默认命名/模板──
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
  context.fillStyle = biCanvasTheme('dark').canvasBg;
  context.fillRect(0, 0, canvas.width, canvas.height);
  return canvas.toDataURL('image/jpeg', 0.72);
};

const submitCreate = async () => {
  if (!createForm.name.trim()) {
    return notifyWarning('请输入大屏名称');
  }
  // 从模板创建：以模板新增副本（不影响源模板），成功后进编辑器
  if (createMode.value === 'template') {
    if (!createTemplateId.value) {
      return notifyWarning('请选择模板');
    }
    creating.value = true;
    try {
      const res = await useTemplate(createTemplateId.value, { panelName: createForm.name });
      notifySuccess('已从模板创建，正在打开编辑器');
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
      panelStyle: JSON.stringify({ width: w, height: h, backgroundColor: biCanvasTheme('dark').canvasBg, theme: 'dark' }),
      snapshot: createBlankSnapshot(w, h)
    });
    notifySuccess('创建成功');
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
  if (item?.canEdit === false) {
    notifyWarning('仅驾驶舱创建者可编辑该驾驶舱');
    return;
  }
  router.push(`/bi/dashboard/editor/${item.id}`);
};

const handlePreview = item => {
  previewPanel.value = item;
};

const openPublishDialog = item => {
  if (!ensurePermission('bi:panel:publish')) return;
  publishingPanel.value = item;
  publishVisible.value = true;
};

const onPanelPublished = () => {
  loadData();
  notifySuccess('发布成功');
};

const submitHomeScope = async () => {
  if (!homePanel.value) return;
  if (homeForm.scopeType === 'ROLE_GROUP' && !homeForm.scopeId) {
    notifyWarning('请选择角色组');
    return;
  }
  if (homeForm.scopeType === 'ROLE' && !homeForm.scopeId) {
    notifyWarning('请选择角色');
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
    notifySuccess(`已设为${label}首页驾驶舱`);
    homeVisible.value = false;
  } catch (e) {
    console.error(e);
  } finally {
    homeSaving.value = false;
  }
};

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
      notifySuccess('删除成功');
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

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
      notifySuccess('模板已导出');
    });
  } catch (e) {
    console.error(e);
    notifyError('导出失败');
  }
};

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
  // 角色级首页需要角色选项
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
      notifySuccess('已取消发布');
      loadData();
    });
  } catch (e) {
    console.error(e);
  }
};

const commandSetMyHome = async item => {
  try {
    await runWithCardLoading(item, async () => {
      await setPanelHomeScope(item.id, { scopeType: 'USER' });
      notifySuccess(`已将「${item.name}」设为我的首页`);
      loadCurrentHomeId();
    });
  } catch (e) {
    console.error(e);
  }
};

const commandUnsetMyHome = async item => {
  try {
    await runWithCardLoading(item, async () => {
      await deleteHomeScope('USER', myUserId.value);
      await loadCurrentHomeId();
      if (currentHomeId.value === String(item.id)) {
        const label = homeSourceLabel(currentHomeSource.value);
        notifyWarning(`已取消我的首页；该驾驶舱同时是${label || '系统'}首页，首页展示保持不变`);
      } else {
        notifySuccess('已取消我的首页');
      }
    });
  } catch (e) {
    console.error(e);
  }
};

const commandSetDefault = async item => {
  if (!ensurePermission('bi:panel:set-default')) return;
  try {
    await runWithCardLoading(item, async () => {
      await setPanelDefault(item.id);
      notifySuccess(`已将「${item.name}」设为系统内置`);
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
      notifySuccess('已取消系统内置');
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

let _autoFilterTimer = null;
watch(() => [keyword.value, sortField.value], () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => loadData(), 300);
});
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
  box-shadow: var(--ai-shadow-raised);
}
.card-preview {
  position: relative;
  height: 160px;
  overflow: hidden;
  background: var(--ai-canvas-bg-deep);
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
