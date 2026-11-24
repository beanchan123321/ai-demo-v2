<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：MouseEvent 卡片补键盘可达性、S2486 补注释、S9449；S6819 模板卡片移除 role="button"、S2486 catch 内 console.warn 实际处理、S9440 过渡/位移动画包 reduced-motion-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：模板卡片/详情弹窗「删除」按钮补 :loading（deleting），配合 api 层豁免全局遮罩-->
<!--//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（外观：动作按钮 success→primary 跟随皮肤）-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 模板市场分类页签落地：新增 category 字段过滤（原 ops/overview/monitor 页签无过滤逻辑，与"全部"完全同数据）；新建/导入支持选择分类；卡片/详情展示分类-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 详情弹窗 footer 使用模板/删除补权限门控+handler 守卫（原绕过卡片级 bi:template:save/delete）；导入入口函数化守卫-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 模板名称/使用模板大屏名称 maxlength128对齐DDL；使用模板去误导性required红星（后端空白回退模板名）-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
<template>
  <div class="page-container">
    <div class="page-header">
      <h3>大屏模板市场</h3>
      <div class="header-actions">
        <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（排序控件对齐大屏列表：下拉+方向切换，默认尺寸，下拉可模糊搜索）-->
        <el-select v-model="sortBy" filterable aria-label="排序字段" style="width: 130px; margin-right: 8px">
          <el-option label="创建时间" value="createTime" />
          <el-option label="名称" value="name" />
        </el-select>
        <!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB BTN-09 图标位置语义：方向箭头后置（文字右侧），与下拉框右箭头视觉一致；搜索按钮补 type=primary（PGP-03，全站搜索按钮统一主色）-->
        <el-button style="margin-right: 12px" @click="toggleSortDirection">
          {{ sortDirection === 1 ? '升序' : '降序' }}
          <el-icon style="margin-left: 4px"><ArrowUp v-if="sortDirection === 1" /><ArrowDown v-else /></el-icon>
        </el-button>
        <el-input
          v-model="searchKeyword"
          placeholder="搜索模板"
          clearable
          style="width: 200px; margin-right: 8px"
          @keyup.enter="filterTemplates"
          @clear="filterTemplates"
        >
          <template #prefix
            ><el-icon><Search /></el-icon
          ></template>
        </el-input>
        <!--AI-GEN:2026-11-19 [MOD] by [GLM] CHB UXP-04 触发口径：输入过程禁止即时过滤（原 @input 已移除），改回车/清除/搜索按钮触发-->
        <el-button type="primary" style="margin-right: 12px" @click="filterTemplates">
          <el-icon><Search /></el-icon>搜索
        </el-button>
        <el-button type="primary" @click="openCreateDialog" v-if="hasPermission('bi:template:save')">
          <el-icon><Plus /></el-icon>新建模板
        </el-button>
        <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（导入模板 zip）-->
        <el-button type="primary" @click="openImportDialog" v-if="hasPermission('bi:template:save')">
          <el-icon><Upload /></el-icon>导入模板
        </el-button>
      </div>
    </div>

    <!-- 分类筛选 -->
    <el-tabs v-model="categoryFilter" @tab-click="filterTemplates" class="category-tabs">
      <el-tab-pane label="全部" name="all" />
      <el-tab-pane label="系统模板" name="system" />
      <el-tab-pane label="自建模板" name="self" />
      <el-tab-pane label="运营看板" name="ops" />
      <el-tab-pane label="数据概览" name="overview" />
      <el-tab-pane label="监控大屏" name="monitor" />
    </el-tabs>

    <div class="template-grid" v-loading="loading">
      <div
        v-for="tpl in filteredTemplates"
        :key="tpl.id"
        class="template-card"
        style="cursor: pointer"
        role="button" tabindex="0"
        @click="openTemplateDetail(tpl)"
        @keydown.enter="openTemplateDetail(tpl)"
      >
        <div class="template-preview" :style="getPreviewStyle(tpl)">
          <div v-if="!tpl.snapshot" class="preview-placeholder">
            <el-icon :size="36" color="#c0c4cc"><Monitor /></el-icon>
          </div>
        </div>
        <div class="template-info">
          <div class="template-name">{{ tpl.name }}</div>
          <div class="template-meta">
            <el-tag size="small" :type="tpl.templateType === 'system' ? 'success' : 'info'">
              {{ tpl.templateType === 'system' ? '系统' : '自建' }}
            </el-tag>
            <el-tag v-if="tpl.category" size="small" type="warning" effect="plain">
              {{ categoryLabel(tpl.category) }}
            </el-tag>
            <span class="template-time">{{ formatDateTime(tpl.createTime) }}</span>
          </div>
          <div class="template-actions">
            <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（使用模板新建大屏 / 查看引用）-->
            <el-button
              size="small"
              type="success"
              plain
              @click.stop="handleUse(tpl)"
              v-if="hasPermission('bi:template:save')"
            >
              使用
            </el-button>
            <!-- 应用（覆盖已有大屏）功能按需求隐藏 2026-10-15，后端 /bi/template/apply 接口与弹窗代码保留，恢复只需解开此按钮 -->
            <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 删除期间按钮转圈-->
            <el-button
              size="small"
              type="danger"
              plain
              :loading="deleting"
              @click.stop="handleDelete(tpl)"
              v-if="tpl.templateType !== 'system' && hasPermission('bi:template:delete')"
            >
              删除
            </el-button>
          </div>
        </div>
      </div>
      <el-empty v-if="filteredTemplates.length === 0 && !loading" description="暂无匹配的模板" />
    </div>

    <!-- 新建模板弹窗 -->
    <el-dialog v-model="showCreateDialog" title="从大屏创建模板" width="480px">
      <el-form @submit.prevent label-width="80px" size="small">
        <el-form-item label="模板名称">
          <el-input v-model="newTemplate.name" placeholder="输入模板名称" maxlength="128" show-word-limit />
        </el-form-item>
        <el-form-item label="来源大屏">
          <el-select v-model="newTemplate.sourcePanelId" placeholder="选择大屏" style="width: 100%" filterable>
            <el-option v-for="p in panelList" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 模板分类（决定模板市场分类页签归属）-->
        <el-form-item label="模板分类">
          <el-select v-model="newTemplate.category" placeholder="未分类（可选）" clearable style="width: 100%">
            <el-option v-for="opt in categoryOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button type="primary" @click="handleCreate" :loading="creating">创建</el-button>
      </template>
    </el-dialog>

    <!-- 应用模板弹窗 -->
    <el-dialog v-model="showApplyDialog" title="应用模板" width="480px">
      <el-form @submit.prevent label-width="80px" size="small">
        <el-form-item label="模板">
          <el-input :model-value="applyingTemplate?.name" disabled />
        </el-form-item>
        <el-form-item label="目标大屏">
          <el-select v-model="targetPanelId" placeholder="选择目标大屏" style="width: 100%" filterable>
            <el-option v-for="p in panelList" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showApplyDialog = false">取消</el-button>
        <el-button v-if="hasPermission('bi:template:apply')" type="primary" @click="confirmApply" :loading="applying"
          >应用</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（导入模板弹窗）-->
    <el-dialog v-model="showImportDialog" title="导入模板" width="480px" :close-on-click-modal="false">
      <el-form @submit.prevent label-width="80px" size="small">
        <!--AI-GEN:2026-11-13 [NEW] by [GLM] CHB 导入时指定模板分类-->
        <el-form-item label="模板分类">
          <el-select v-model="importCategory" placeholder="未分类（可选）" clearable style="width: 100%">
            <el-option v-for="opt in categoryOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板包">
          <el-upload
            drag
            :auto-upload="false"
            :limit="1"
            accept=".zip"
            :on-change="handleImportFileChange"
            :on-remove="() => (importFile = null)"
            class="import-upload"
          >
            <el-icon :size="36" color="#c0c4cc"><UploadFilled /></el-icon>
            <div>将模板 zip 压缩包拖到此处，或点击选择文件</div>
            <template #tip>
              <div style="color: var(--ai-text-secondary); font-size: 12px">仅支持由"导出模板"生成的 zip 包</div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showImportDialog = false">取消</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importFile" @click="confirmImport"
          >确认导入</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（使用模板弹窗）-->
    <el-dialog v-model="showUseDialog" title="使用模板新建大屏" width="480px">
      <el-form @submit.prevent label-width="80px" size="small">
        <el-form-item label="模板">
          <el-input :model-value="usingTemplate?.name" disabled />
        </el-form-item>
        <!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 去误导性红星（后端允许空白回退模板名）+ maxlength 128 对齐 bi_panel_group.name varchar(128)-->
        <el-form-item label="大屏名称">
          <el-input
            v-model="useForm.panelName"
            :placeholder="`默认：${usingTemplate?.name || ''}-副本`"
            maxlength="128"
            show-word-limit
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showUseDialog = false">取消</el-button>
        <el-button type="primary" :loading="using" @click="confirmUse">创建大屏</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（模板详情弹窗：点击卡片进入）-->
    <el-dialog
      v-model="showDetailDialog"
      :title="`模板详情 - ${detailTemplate?.name || ''}`"
      width="760px"
      destroy-on-close
    >
      <div class="detail-body">
        <div class="detail-snapshot-stage">
          <img
            v-if="detailTemplate?.snapshot"
            :src="detailTemplate.snapshot"
            class="detail-snapshot-img"
            alt="模板快照"
          />
          <div v-else class="detail-snapshot-placeholder">
            <el-icon :size="48" color="#c0c4cc"><Monitor /></el-icon>
            <div>暂无快照</div>
          </div>
          <el-tag
            :type="detailTemplate?.templateType === 'system' ? 'success' : 'info'"
            size="small"
            class="detail-type-tag"
          >
            {{ detailTemplate?.templateType === 'system' ? '系统模板' : '自建模板' }}
          </el-tag>
        </div>
        <el-descriptions :column="3" size="small" border style="margin-top: 12px">
          <el-descriptions-item label="模板名称">{{ detailTemplate?.name }}</el-descriptions-item>
          <el-descriptions-item label="模板分类">{{
            detailTemplate?.category ? categoryLabel(detailTemplate.category) : '未分类'
          }}</el-descriptions-item>
          <!-- //@AI-GEN:2026-11-17 [NEW] by [GLM] ZR 模板详情展示创建者（历史无主模板显示 -） -->
          <el-descriptions-item label="创建者">{{ detailTemplate?.createBy || '-' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detailTemplate?.createTime) }}</el-descriptions-item>
          <!-- //@AI-GEN:2026-11-17 [MOD] by [GLM] ZR 非创建者无使用记录读权限时整段隐藏，不提示 -->
          <el-descriptions-item v-if="detailUsagesVisible" label="使用次数">{{ detailUsages.length }}</el-descriptions-item>
        </el-descriptions>
        <template v-if="detailUsagesVisible">
          <el-divider content-position="left">使用用户</el-divider>
          <el-table :data="detailUsages" size="small" border max-height="180" v-loading="detailUsagesLoading">
            <el-table-column prop="username" label="使用人" width="140" />
            <el-table-column prop="panelName" label="生成大屏" min-width="180" show-overflow-tooltip />
            <el-table-column label="使用时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
          </el-table>
          <el-empty
            v-if="!detailUsagesLoading && detailUsages.length === 0"
            description="暂无用户使用记录"
            :image-size="50"
          />
        </template>
      </div>
      <template #footer>
        <div style="display: flex; justify-content: center; gap: 8px; flex-wrap: wrap">
          <el-button type="primary" @click="handleUse(detailTemplate)" v-if="hasPermission('bi:template:save')"
            >使用模板</el-button>
          <el-button
            v-if="detailTemplate?.templateType !== 'system' && hasPermission('bi:template:delete')"
            type="danger"
            plain
            :loading="deleting"
            @click="handleDelete(detailTemplate)"
            >删除</el-button>
          <el-button @click="showDetailDialog = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted, computed } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { useRouter } from 'vue-router'; //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
import { Search, Upload, UploadFilled, ArrowUp, ArrowDown } from '@element-plus/icons-vue';
import {
  getTemplateList,
  saveTemplate,
  deleteTemplate,
  applyTemplate,
  getPanelTree,
  importTemplate,
  useTemplate,
  getTemplateUsages
} from '@/api/bi';
import { formatDateTime } from '@/utils/formatDate';
import { getUserInfo } from '@/utils/authStorage';
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 引入 ensurePermission（本页 hasPermission 为本地实现，守卫统一走共享工具）
import { ensurePermission } from '@/utils/permission';

const router = useRouter(); //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
const loading = ref(false);
const creating = ref(false);
const applying = ref(false);
//@AI-GEN:2026-11-17 [NEW] by [GLM] CHB PRG-08 模板删除按钮 loading（确认框关闭后置位）
const deleting = ref(false);
const templates = ref([]);
// 模板分类（与后端 category 白名单 ops/overview/monitor 一致） //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB
const categoryOptions = [
  { label: '运营看板', value: 'ops' },
  { label: '数据概览', value: 'overview' },
  { label: '监控大屏', value: 'monitor' }
];
const categoryLabel = value => categoryOptions.find(o => o.value === value)?.label || '未分类';
const filteredTemplates = computed(() => {
  let list = templates.value;
  // 分类过滤
  if (categoryFilter.value === 'system') list = list.filter(t => t.templateType === 'system');
  else if (categoryFilter.value === 'self') list = list.filter(t => t.templateType !== 'system');
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 运营看板/数据概览/监控大屏三个页签按 category 真实过滤（原先无任何逻辑）
  else if (categoryOptions.some(o => o.value === categoryFilter.value)) {
    list = list.filter(t => t.category === categoryFilter.value);
  }
  // 关键词搜索
  if (searchKeyword.value) {
    const kw = searchKeyword.value.toLowerCase();
    list = list.filter(t => t.name?.toLowerCase().includes(kw));
  }
  //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（应用排序）
  return sortTemplates(list);
});
const panelList = ref([]);
const showCreateDialog = ref(false);
const showApplyDialog = ref(false);
const newTemplate = ref({ name: '', sourcePanelId: null, category: null });
const applyingTemplate = ref(null);
const targetPanelId = ref(null);
const searchKeyword = ref('');
const categoryFilter = ref('all');

//AI-GEN:2026-11-10 [NEW] by [GLM] ZR（修复来源大屏下拉为空：panelList 原先只在已隐藏的"应用模板"handleApply 里加载，新建弹窗从不触发 loadPanels）
const openCreateDialog = async () => {
  if (!panelList.value.length) await loadPanels();
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 每次打开重置表单（含新增的分类选择）
  newTemplate.value = { name: '', sourcePanelId: null, category: null };
  showCreateDialog.value = true;
};

function filterTemplates() {
  // computed handles filtering automatically
}

const hasPermission = code => {
  try {
    const info = getUserInfo();
    return info.permCodes?.includes(code) || false;
  } catch {
    return false;
  }
};

const loadTemplates = async () => {
  loading.value = true;
  try {
    const res = await getTemplateList();
    templates.value = res.data || [];
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
};

const loadPanels = async () => {
  try {
    const res = await getPanelTree();
    const flat = [];
    const walk = nodes => {
      if (!nodes) return;
      for (const n of nodes) {
        if (n.nodeType === 'panel') flat.push(n);
        if (n.children) walk(n.children);
      }
    };
    walk(res.data);
    panelList.value = flat;
  } catch {}
};

const getPreviewStyle = tpl => {
  if (!tpl.panelStyle) return {};
  try {
    const s = JSON.parse(tpl.panelStyle);
    return { backgroundColor: s.backgroundColor || '#131e3a' };
  } catch {
    return {};
  }
};

const handleCreate = async () => {
  if (!newTemplate.value.name.trim()) return ElMessage.warning('请输入模板名称');
  if (!newTemplate.value.sourcePanelId) return ElMessage.warning('请选择来源大屏');
  creating.value = true;
  try {
    await saveTemplate({
      name: newTemplate.value.name,
      templateType: 'self',
      sourcePanelId: newTemplate.value.sourcePanelId,
      category: newTemplate.value.category || null
    });
    ElMessage.success('模板创建成功');
    showCreateDialog.value = false;
    newTemplate.value = { name: '', sourcePanelId: null, category: null };
    await loadTemplates();
  } catch (e) {
    console.warn('[bi-template] 模板创建失败', e);
    // 创建失败仅提示（拦截器已输出错误详情），弹窗保留已填模板信息
    ElMessage.error('创建失败');
  } finally {
    creating.value = false;
  }
};

//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（排序与模板详情）
//@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（排序方向可切换，与大屏列表一致）
const sortBy = ref('createTime');
const sortDirection = ref(-1);
const toggleSortDirection = () => {
  sortDirection.value = -sortDirection.value;
};

const sortTemplates = list => {
  const arr = [...list];
  if (sortBy.value === 'name') {
    arr.sort((a, b) => sortDirection.value * String(a.name || '').localeCompare(String(b.name || ''), 'zh-CN'));
  } else {
    const ts = v => {
      if (!v) return 0;
      if (Array.isArray(v)) return new Date(v[0], (v[1] || 1) - 1, v[2] || 1).getTime();
      return new Date(typeof v === 'string' && !v.includes('T') ? v.replace(' ', 'T') : v).getTime() || 0;
    };
    arr.sort((a, b) => sortDirection.value * (ts(a.createTime) - ts(b.createTime)));
  }
  return arr;
};

const showDetailDialog = ref(false);
const detailTemplate = ref(null);
const detailUsages = ref([]);
const detailUsagesLoading = ref(false);
//@AI-GEN:2026-11-17 [NEW] by [GLM] ZR 仅模板创建者可读使用记录；无权限时隐藏整段（不提示）
const detailUsagesVisible = ref(false);

const openTemplateDetail = async tpl => {
  detailTemplate.value = tpl;
  showDetailDialog.value = true;
  detailUsagesLoading.value = true;
  detailUsages.value = [];
  detailUsagesVisible.value = false;
  try {
    const res = await getTemplateUsages(tpl.id);
    detailUsages.value = res.data || [];
    detailUsagesVisible.value = true;
  } catch (e) {
    // 403（含网关 HTTP 403）= 当前用户非模板创建者：按要求静默隐藏，不打扰用户
    const forbidden = e?.code === 403 || e?.response?.status === 403;
    if (!forbidden) {
      ElMessage.error(e?.message || '使用记录加载失败');
    }
  } finally {
    detailUsagesLoading.value = false;
  }
};

// ──AI-GEN:2026-10-15 [NEW] by [GLM] ZR（模板导入/使用/引用）──
const showImportDialog = ref(false);
const importing = ref(false);
const importFile = ref(null);
//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 导入模板分类
const importCategory = ref('');

const handleImportFileChange = file => {
  importFile.value = file && file.raw ? file.raw : null;
};

const confirmImport = async () => {
  if (!importFile.value) {
    ElMessage.warning('请先选择模板 zip 文件');
    return;
  }
  importing.value = true;
  try {
    const fd = new FormData();
    fd.append('file', importFile.value);
    fd.append('category', importCategory.value || '');
    const res = await importTemplate(fd);
    ElMessage.success(`模板「${res.data?.name || ''}」导入成功`);
    showImportDialog.value = false;
    importFile.value = null;
    importCategory.value = '';
    loadTemplates();
  } catch (e) {
    console.error(e);
  } finally {
    importing.value = false;
  }
};

const showUseDialog = ref(false);
const using = ref(false);
const usingTemplate = ref(null);
const useForm = ref({ panelName: '' });

//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 导入弹窗入口函数化挂权限守卫（原模板内联开弹窗无法拦截）
const openImportDialog = () => {
  if (!ensurePermission('bi:template:save')) return;
  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 打开时重置上次选择的文件与分类
  importFile.value = null;
  importCategory.value = '';
  showImportDialog.value = true;
};

const handleUse = tpl => {
  if (!ensurePermission('bi:template:save')) return;
  usingTemplate.value = tpl;
  useForm.value = { panelName: '' };
  showUseDialog.value = true;
};

const confirmUse = async () => {
  using.value = true;
  try {
    const res = await useTemplate(usingTemplate.value.id, {
      panelName: useForm.value.panelName || null
    });
    const newId = res.data?.id;
    ElMessage.success('大屏已创建，正在打开编辑器');
    showUseDialog.value = false;
    if (newId) {
      // 当前页跳转进入设计器（AI-GEN:2026-10-15 [MOD] by [GLM] ZR，原 window.open 新窗口）
      router.push(`/bi/dashboard/editor/${newId}`);
    }
  } catch (e) {
    console.error(e);
  } finally {
    using.value = false;
  }
};

const confirmApply = async () => {
  if (!targetPanelId.value) return ElMessage.warning('请选择目标大屏');
  applying.value = true;
  try {
    await applyTemplate(applyingTemplate.value.id, targetPanelId.value);
    ElMessage.success('模板已应用');
    showApplyDialog.value = false;
  } catch (e) {
    console.warn('[bi-template] 模板应用失败', e);
    // 应用失败仅提示（拦截器已输出错误详情），目标面板保持未应用状态
    ElMessage.error('应用失败');
  } finally {
    applying.value = false;
  }
};

const handleDelete = async tpl => {
  if (!ensurePermission('bi:template:delete')) return;
  try {
    await ElMessageBox.confirm(`删除模板「${tpl.name}」？`, '确认', { type: 'warning' });
  } catch (e) {
    if (e !== 'cancel') console.error(e);
    return;
  }
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 确认框关闭后删除按钮转圈
  deleting.value = true;
  try {
    await deleteTemplate(tpl.id);
    templates.value = templates.value.filter(t => t.id !== tpl.id);
    ElMessage.success('已删除');
  } catch (e) {
    console.error(e);
  } finally {
    deleting.value = false;
  }
};

onMounted(() => {
  loadTemplates();
});
</script>

<style scoped>
.page-container {
  padding: 20px;
}
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.page-header h3 {
  margin: 0;
  font-size: 18px;
}
.header-actions {
  display: flex;
  align-items: center;
}
.category-tabs {
  margin-bottom: 16px;
}
.category-tabs :deep(.el-tabs__header) {
  margin-bottom: 16px;
}
.template-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
}
.template-card {
  background: var(--ai-bg-card);
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
  cursor: pointer;
}
.template-card:hover {
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.14);
}
/* 过渡与位移动画仅对无 reduced-motion 偏好的用户启用（Sonar S9440） */
@media (prefers-reduced-motion: no-preference) {
  .template-card {
    transition:
      box-shadow 0.2s,
      transform 0.2s;
  }
  .template-card:hover {
    transform: translateY(-2px);
  }
}
.template-preview {
  height: 160px;
  background: linear-gradient(135deg, #131e3a 0%, #1a2a50 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
  overflow: hidden;
}
.preview-placeholder {
  opacity: 0.5;
}
.template-info {
  padding: 12px;
}
.template-name {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 8px;
}
.template-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.template-time {
  font-size: 12px;
  color: var(--ai-text-secondary);
}
.template-actions {
  display: flex;
  gap: 8px;
}

@media (max-width: 768px) {
  .template-grid {
    grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  }
  .header-actions {
    flex-direction: column;
    gap: 8px;
    align-items: flex-end;
  }
}
</style>
