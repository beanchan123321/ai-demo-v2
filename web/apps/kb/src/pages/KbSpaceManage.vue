<template>
  <AiPageShell class="kb-space-page">
    <AiFilterBar
      :model="query"
      @search="onSearch"
      @reset="resetSearch"
    >
      <el-form-item label="关键字">
        <el-input
          v-model="query.keyword"
          placeholder="知识库名称"
          clearable
          style="width: 220px"
          @keyup.enter="onSearch"
        />
      </el-form-item>
      <template #actions>
        <el-button
          v-if="hasPermission('kb:base:edit')"
          class="ai-btn-primary"
          :icon="Plus"
          @click="openBaseDialog()"
        >
          新建知识库
        </el-button>
      </template>
      <template
        v-if="query.keyword"
        #chips
      >
        <span class="ai-filter-chip">
          关键字：{{ query.keyword }}
          <el-button
            link
            size="small"
            @click="resetSearch"
          >×</el-button>
        </span>
      </template>
    </AiFilterBar>

    <AiProTable
      v-model:page-num="query.pageNum"
      v-model:page-size="query.pageSize"
      :data="bases"
      :loading="loading"
      :first-loading="firstLoading"
      :load-error="loadError"
      :total="total"
      empty-text="暂无符合条件的知识库空间"
      :row-actions="getBaseRowActions"
      @retry="loadBases"
      @page-change="loadBases"
    >
      <template #empty-actions>
        <el-button
          v-if="hasPermission('kb:base:edit')"
          class="ai-btn-primary"
          @click="openBaseDialog()"
        >
          新建知识库
        </el-button>
      </template>
      <el-table-column
        prop="name"
        label="知识库名称"
        min-width="160"
        show-overflow-tooltip
      />
      <el-table-column
        prop="description"
        label="描述"
        min-width="220"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          {{ row.description || '-' }}
        </template>
      </el-table-column>
      <el-table-column
        label="可见范围"
        min-width="200"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          {{ formatVisibility(row) }}
        </template>
      </el-table-column>
      <el-table-column
        prop="updatedAt"
        label="更新时间"
        width="180"
      >
        <template #default="{ row }">
          <span class="ai-kpi-num">{{ formatDateTime(row.updatedAt) }}</span>
        </template>
      </el-table-column>
    </AiProTable>

    <AiFormDrawer
      v-model="baseDialog.visible"
      :title="baseDialog.id ? '编辑知识库' : '新建知识库'"
      size="md"
      :saving="baseSubmit.saving.value"
      :saved="baseSubmit.saved.value"
      :submit-disabled="!baseDirty.isDirty.value"
      :dirty-guard="baseDirty"
      @submit="saveBase"
    >
      <el-form
        ref="baseFormRef"
        :model="baseDialog.form"
        :rules="baseRules"
        class="ai-form kb-space-form"
        label-width="124px"
      >
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="baseDialog.form.name"
            maxlength="128"
            show-word-limit
          />
        </el-form-item>
        <el-form-item
          label="描述"
          prop="description"
        >
          <el-input
            v-model="baseDialog.form.description"
            type="textarea"
            :rows="3"
            maxlength="512"
          />
        </el-form-item>
        <el-form-item
          label="可见组织"
          prop="aclDeptIds"
        >
          <div
            class="dept-picker-field"
            @click="openDeptPicker"
          >
            <div class="dept-picker-tags">
              <template v-if="baseDialog.form.aclDeptIds.length">
                <el-tag
                  v-for="deptId in baseDialog.form.aclDeptIds"
                  :key="deptId"
                  size="small"
                  closable
                  @close.stop="removeSelectedDept(deptId)"
                >
                  {{ deptNameMap[deptId] || `#${deptId}` }}
                </el-tag>
              </template>
              <span
                v-else
                class="dept-picker-placeholder"
              >
                留空不按组织限制
              </span>
            </div>
            <div class="dept-picker-actions">
              <el-button
                v-if="baseDialog.form.aclDeptIds.length"
                size="small"
                link
                type="info"
                @click.stop="baseDialog.form.aclDeptIds = []"
              >
                清空
              </el-button>
              <el-button
                size="small"
                link
                type="primary"
                @click.stop="openDeptPicker"
              >
                选择组织
              </el-button>
            </div>
          </div>
        </el-form-item>
        <el-form-item
          label="可见人员"
          prop="aclUserIds"
        >
          <el-select
            v-model="baseDialog.form.aclUserIds"
            multiple
            clearable
            filterable
            placeholder="留空不按人员限制（组织与人员均留空则租户内公开）"
            style="width: 100%"
          >
            <el-option
              v-for="u in userOptions"
              :key="u.id"
              :label="u.realName ? `${u.realName} (${u.username})` : u.username"
              :value="u.id"
            />
          </el-select>
        </el-form-item>
        <el-divider
          content-position="left"
          class="kb-space-divider"
        >
          RAG 切块与检索策略（仅关联逻辑别名，不存密钥）
        </el-divider>
        <div class="rag-config-grid">
          <el-form-item label="切块大小 (字符)">
            <el-input-number
              v-model="baseDialog.form.ragChunkSize"
              :min="100"
              :max="2000"
              :step="50"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="切块重叠度">
            <el-input-number
              v-model="baseDialog.form.ragChunkOverlap"
              :min="0"
              :max="500"
              :step="10"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="默认 TopK">
            <el-input-number
              v-model="baseDialog.form.ragTopK"
              :min="1"
              :max="20"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="Rerank 阈值">
            <el-input-number
              v-model="baseDialog.form.ragRerankThreshold"
              :min="0"
              :max="1"
              :step="0.05"
              :precision="2"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="向量权重">
            <el-input-number
              v-model="baseDialog.form.ragVectorWeight"
              :min="0"
              :max="1"
              :step="0.1"
              :precision="2"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="BM25 权重">
            <el-input-number
              v-model="baseDialog.form.ragBm25Weight"
              :min="0"
              :max="1"
              :step="0.1"
              :precision="2"
              style="width: 100%"
            />
          </el-form-item>
        </div>
        <el-form-item label="关联网关模型别名">
          <el-select
            v-model="baseDialog.form.ragModelLogicCode"
            filterable
            clearable
            :loading="modelLoading"
            placeholder="请选择网关模型别名"
            style="width: 100%"
          >
            <el-option
              v-for="m in modelOptions"
              :key="m.logicCode"
              :label="m.actualModelName ? `${m.logicCode} (${m.actualModelName})` : m.logicCode"
              :value="m.logicCode"
            >
              <div class="model-option-row">
                <span>{{ m.logicCode }}</span>
                <span class="model-option-meta">
                  {{ [m.actualModelName, m.provider].filter(Boolean).join(' · ') }}
                </span>
              </div>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="启用 Rerank 精排">
          <el-switch v-model="baseDialog.form.ragRerankEnabled" />
        </el-form-item>
      </el-form>
    </AiFormDrawer>

    <el-dialog
      v-model="deptPicker.visible"
      title="选择可见组织"
      width="780px"
      class="ai-dialog dept-picker-dialog"
      append-to-body
      :close-on-click-modal="false"
    >
      <div class="dept-picker-mode-bar">
        <div class="dept-mode-switch">
          <button
            type="button"
            class="dept-mode-btn"
            :class="{ 'is-active': deptPicker.mode === 'self' }"
            @click="deptPicker.mode = 'self'"
          >
            仅选当前单位
          </button>
          <button
            type="button"
            class="dept-mode-btn"
            :class="{ 'is-active': deptPicker.mode === 'subtree' }"
            @click="deptPicker.mode = 'subtree'"
          >
            当前单位及所有子单位
          </button>
        </div>
        <span class="dept-picker-mode-hint">
          {{ deptPicker.mode === 'subtree' ? '勾选或取消节点时，同步包含或移除其全部下级单位' : '仅勾选或取消当前点击的单个单位' }}
        </span>
      </div>

      <div class="dept-picker-split">
        <div class="dept-picker-pane">
          <div class="dept-picker-pane-header">
            <el-input
              v-model="deptPicker.keyword"
              placeholder="搜索单位/部门名称…"
              clearable
              size="small"
              :prefix-icon="Search"
            />
            <div class="dept-picker-tree-tools">
              <el-button
                size="small"
                link
                @click="toggleExpandAllDepts(true)"
              >
                展开全部
              </el-button>
              <el-button
                size="small"
                link
                @click="toggleExpandAllDepts(false)"
              >
                收起全部
              </el-button>
            </div>
          </div>
          <div class="dept-picker-pane-body">
            <AiEmptyState
              v-if="!deptTree.length"
              description="暂无组织数据"
              compact
            />
            <el-tree
              v-else
              ref="deptPickerTreeRef"
              :data="deptTree"
              node-key="id"
              show-checkbox
              check-strictly
              :default-expanded-keys="deptDefaultExpandedKeys"
              :filter-node-method="filterDeptNode"
              :props="{ label: 'name', children: 'children' }"
              class="dept-picker-tree"
              @check="onDeptPickerCheck"
            >
              <template #default="{ node, data }">
                <div class="dept-tree-node">
                  <div class="dept-tree-node-main">
                    <el-icon class="dept-tree-icon">
                      <OfficeBuilding />
                    </el-icon>
                    <span class="dept-tree-label">{{ node.label }}</span>
                  </div>
                  <span
                    v-if="data.children?.length"
                    class="dept-tree-children-count"
                  >
                    {{ data.children.length }} 子级
                  </span>
                </div>
              </template>
            </el-tree>
          </div>
        </div>

        <div class="dept-picker-pane dept-picker-pane--selected">
          <div class="dept-picker-pane-header dept-picker-pane-header--selected">
            <span class="dept-picker-selected-title">
              已选单位
              <el-tag
                size="small"
                round
                type="primary"
              >
                {{ deptPicker.checkedIds.length }}
              </el-tag>
            </span>
            <el-button
              v-if="deptPicker.checkedIds.length"
              size="small"
              link
              type="danger"
              @click="clearDeptPickerSelection"
            >
              清空
            </el-button>
          </div>
          <div class="dept-picker-pane-body">
            <div
              v-if="!deptPicker.checkedIds.length"
              class="dept-picker-empty"
            >
              <span>暂未选择组织</span>
              <span class="dept-picker-empty-sub">留空表示不按组织限制</span>
            </div>
            <div
              v-else
              class="dept-selected-list"
            >
              <div
                v-for="id in deptPicker.checkedIds"
                :key="id"
                class="dept-selected-item"
              >
                <div class="dept-selected-item-name">
                  <el-icon class="dept-tree-icon">
                    <OfficeBuilding />
                  </el-icon>
                  <span>{{ deptNameMap[id] || `#${id}` }}</span>
                </div>
                <el-button
                  link
                  size="small"
                  class="dept-selected-remove"
                  @click="removeDeptPickerId(id)"
                >
                  ×
                </el-button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <template #footer>
        <el-button
          class="ai-btn-secondary"
          @click="deptPicker.visible = false"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          @click="confirmDeptPicker"
        >
          确定（{{ deptPicker.checkedIds.length }}）
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="catDrawer.visible"
      :title="`分类树 · ${catDrawer.kbName}`"
      class="ai-drawer"
      size="540px"
    >
      <div class="cat-drawer-toolbar">
        <el-input
          v-model="catFilterText"
          placeholder="搜索分类名称…"
          clearable
          :prefix-icon="Search"
          class="cat-filter-input"
        />
        <el-button
          v-if="hasPermission('kb:base:edit')"
          class="ai-btn-primary"
          :icon="Plus"
          @click="openCatDialog(0)"
        >
          新增根分类
        </el-button>
      </div>
      <AiLoadingState
        v-if="catDrawer.loading"
        variant="list"
        :rows="6"
      />
      <AiEmptyState
        v-else-if="!catDrawer.tree.length"
        description="当前知识库暂无分类"
      >
        <template #actions>
          <el-button
            v-if="hasPermission('kb:base:edit')"
            class="ai-btn-primary"
            :icon="Plus"
            @click="openCatDialog(0)"
          >
            新增根分类
          </el-button>
        </template>
      </AiEmptyState>
      <div
        v-else
        class="cat-tree-card"
      >
        <el-tree
          ref="catTreeRef"
          :data="catDrawer.tree"
          node-key="id"
          default-expand-all
          :expand-on-click-node="false"
          :filter-node-method="filterCatNode"
          :props="{ label: 'name', children: 'children' }"
          class="cat-tree"
        >
          <template #default="{ data }">
            <div class="tree-row">
              <div class="tree-node-info">
                <el-icon class="tree-node-icon">
                  <FolderOpened v-if="data.children && data.children.length" />
                  <Document v-else />
                </el-icon>
                <span
                  class="tree-node-label"
                  :title="data.name"
                >{{ data.name }}</span>
                <span
                  v-if="data.children && data.children.length"
                  class="tree-node-count ai-kpi-num"
                >
                  {{ data.children.length }}
                </span>
              </div>
              <span
                v-if="hasPermission('kb:base:edit')"
                class="tree-actions"
              >
                <el-button
                  class="ai-btn-ghost"
                  @click.stop="openCatDialog(data.id)"
                >加子级</el-button>
                <el-button
                  class="ai-btn-ghost ai-btn-ghost--primary"
                  @click.stop="openCatDialog(data.parentId, data)"
                >编辑</el-button>
                <el-button
                  class="ai-btn-ghost ai-btn-ghost--danger"
                  @click.stop="removeCat(data)"
                >删除</el-button>
              </span>
            </div>
          </template>
        </el-tree>
      </div>
    </el-drawer>

    <AiFormDialog
      v-model="catDialog.visible"
      :title="catDialog.id ? '编辑分类' : '新增分类'"
      width="sm"
      :saving="catSubmit.saving.value"
      :saved="catSubmit.saved.value"
      :submit-disabled="!catDirty.isDirty.value"
      :dirty-guard="catDirty"
      @submit="saveCat"
    >
      <el-form
        ref="catFormRef"
        :model="catDialog.form"
        :rules="catRules"
        class="ai-form"
        label-width="84px"
      >
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="catDialog.form.name"
            maxlength="128"
            show-word-limit
          />
        </el-form-item>
        <el-form-item
          label="排序"
          prop="sortOrder"
        >
          <el-input-number
            v-model="catDialog.form.sortOrder"
            :min="0"
            :max="9999"
          />
        </el-form-item>
      </el-form>
    </AiFormDialog>
  </AiPageShell>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref, watch } from 'vue';
import { Document, FolderOpened, OfficeBuilding, Plus, Search } from '@element-plus/icons-vue';
import {
  AiFilterBar,
  AiFormDialog,
  AiFormDrawer,
  AiPageShell,
  AiProTable
} from '@web/shared';
import {
  createCategory,
  createKbBase,
  deleteCategory,
  deleteKbBase,
  getCategoryTree,
  getKbBasePage,
  updateCategory,
  updateKbBase
} from '@web/shared/src/api/kb/index.js';
import { listAiModels } from '@web/shared/src/api/aiGateway/index.js';
import { getDeptTree } from '@web/shared/src/api/department.js';
import { getUserPage } from '@web/shared/src/api/user-manage.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import {
  scrollToFirstFormError,
  useFormDirtyGuard,
  useFormSubmitFlow,
  useKeyboardShortcuts
} from '@web/shared/utils/formUX';
import { confirmDanger, notifyError, notifySuccess } from '@web/shared/utils/notify';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import AiLoadingState from '@web/shared/src/components/AiLoadingState.vue';

const firstLoading = ref(true);
const loading = ref(false);
const loadError = ref('');
const bases = ref([]);
const total = ref(0);
const deptTree = ref([]);
const deptNameMap = ref({});
const deptDefaultExpandedKeys = ref([]);
const deptPickerTreeRef = ref();
const deptPicker = reactive({
  visible: false,
  keyword: '',
  mode: 'subtree',
  checkedIds: []
});
const userOptions = ref([]);
const userNameMap = ref({});
const modelOptions = ref([]);
const modelLoading = ref(false);
const query = reactive({ keyword: '', pageNum: 1, pageSize: 10 });

const baseFormRef = ref();
const baseDialog = reactive({
  visible: false,
  id: null,
  form: {
    name: '',
    description: '',
    aclRoles: '',
    aclDeptIds: [],
    aclUserIds: [],
    ragChunkSize: 300,
    ragChunkOverlap: 40,
    ragTopK: 5,
    ragVectorWeight: 0.6,
    ragBm25Weight: 0.4,
    ragRerankEnabled: true,
    ragRerankThreshold: 0.35,
    ragModelLogicCode: 'chat-fast'
  }
});
const baseRules = { name: [{ required: true, message: '请输入知识库名称', trigger: 'blur' }] };
const baseDirty = useFormDirtyGuard(() => baseDialog.form);
const baseSubmit = useFormSubmitFlow({
  submit: () => (baseDialog.id ? updateKbBase(baseDialog.id, baseDialog.form) : createKbBase(baseDialog.form)),
  onSuccess: () => {
    notifySuccess('保存成功');
    loadBases();
  },
  onError: (err) => {
    notifyError(err?.message || '保存失败，请检查输入');
  },
  close: () => {
    baseDialog.visible = false;
  }
});

const catDrawer = reactive({ visible: false, loading: false, kbId: null, kbName: '', tree: [] });
const catTreeRef = ref();
const catFilterText = ref('');

watch(catFilterText, (val) => {
  catTreeRef.value?.filter(val);
});

function filterCatNode(value, data) {
  if (!value) return true;
  return String(data.name || '').toLowerCase().includes(value.trim().toLowerCase());
}
const catFormRef = ref();
const catDialog = reactive({
  visible: false,
  id: null,
  form: { parentId: 0, name: '', sortOrder: 0 }
});
const catRules = { name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }] };
const catDirty = useFormDirtyGuard(() => catDialog.form);
const catSubmit = useFormSubmitFlow({
  submit: () =>
    catDialog.id
      ? updateCategory(catDialog.id, { ...catDialog.form })
      : createCategory({ kbId: catDrawer.kbId, ...catDialog.form }),
  onSuccess: async () => {
    notifySuccess('保存成功');
    await refreshCategories();
  },
  onError: (err) => {
    notifyError(err?.message || '保存失败，请检查输入');
  },
  close: () => {
    catDialog.visible = false;
  }
});

async function loadBases() {
  loading.value = true;
  loadError.value = '';
  try {
    const res = await getKbBasePage(query);
    bases.value = res.data?.records || [];
    total.value = Number(res.data?.total || 0);
  } catch (err) {
    loadError.value = err?.message || '知识库列表加载失败，请稍后重试';
  } finally {
    loading.value = false;
    firstLoading.value = false;
  }
}

function onSearch() {
  query.pageNum = 1;
  loadBases();
}

function resetSearch() {
  query.keyword = '';
  query.pageNum = 1;
  loadBases();
}

function openBaseDialog(row) {
  baseDialog.id = row?.id || null;
  baseDialog.form = {
    name: row?.name || '',
    description: row?.description || '',
    aclRoles: '',
    aclDeptIds: row?.aclDeptIdList ? [...row.aclDeptIdList] : [],
    aclUserIds: row?.aclUserIdList ? [...row.aclUserIdList] : [],
    ragChunkSize: row?.ragChunkSize ?? 300,
    ragChunkOverlap: row?.ragChunkOverlap ?? 40,
    ragTopK: row?.ragTopK ?? 5,
    ragVectorWeight: row?.ragVectorWeight ?? 0.6,
    ragBm25Weight: row?.ragBm25Weight ?? 0.4,
    ragRerankEnabled: row?.ragRerankEnabled !== false,
    ragRerankThreshold: row?.ragRerankThreshold ?? 0.35,
    ragModelLogicCode: row?.ragModelLogicCode || ''
  };
  if (!baseDialog.id && !baseDialog.form.ragModelLogicCode && modelOptions.value.length) {
    const preferred = modelOptions.value.find((m) => m.logicCode === 'chat-fast') || modelOptions.value[0];
    baseDialog.form.ragModelLogicCode = preferred.logicCode;
  }
  baseDirty.resetBaseline(baseDialog.form);
  baseFormRef.value?.clearValidate();
  baseDialog.visible = true;
}

function handleCloseBaseDialog(done) {
  if (baseSubmit.saving.value) return;
  baseDirty.confirmDiscard(() => {
    if (typeof done === 'function') done();
    else baseDialog.visible = false;
  });
}

function formatVisibility(row) {
  const parts = [];
  if (row.aclDeptIdList?.length) {
    const names = row.aclDeptIdList.map((id) => deptNameMap.value[id] || `#${id}`);
    parts.push(`组织: ${names.join('、')}`);
  }
  if (row.aclUserIdList?.length) {
    const names = row.aclUserIdList.map((id) => userNameMap.value[id] || `#${id}`);
    parts.push(`人员: ${names.join('、')}`);
  }
  return parts.length ? parts.join(' | ') : '租户内公开';
}

function indexDeptNames(nodes, map) {
  for (const n of nodes || []) {
    if (n.id != null) map[n.id] = n.name;
    if (n.children?.length) indexDeptNames(n.children, map);
  }
}

function collectSubtreeIds(node, acc = []) {
  if (!node) return acc;
  if (node.id != null) acc.push(node.id);
  for (const child of node.children || []) {
    collectSubtreeIds(child, acc);
  }
  return acc;
}

watch(
  () => deptPicker.keyword,
  (val) => {
    deptPickerTreeRef.value?.filter(val);
  }
);

function filterDeptNode(value, data) {
  if (!value) return true;
  return String(data.name || '').toLowerCase().includes(value.trim().toLowerCase());
}

async function openDeptPicker() {
  deptPicker.keyword = '';
  deptPicker.checkedIds = [...(baseDialog.form.aclDeptIds || [])];
  deptPicker.visible = true;
  await nextTick();
  deptPickerTreeRef.value?.setCheckedKeys(deptPicker.checkedIds);
}

function onDeptPickerCheck(node, checkedInfo) {
  const checkedSet = new Set(checkedInfo.checkedKeys || []);
  if (deptPicker.mode === 'subtree') {
    const subtreeIds = collectSubtreeIds(node);
    const isNowChecked = checkedSet.has(node.id);
    const nextSet = new Set(deptPicker.checkedIds);
    for (const id of subtreeIds) {
      if (isNowChecked) nextSet.add(id);
      else nextSet.delete(id);
    }
    deptPicker.checkedIds = Array.from(nextSet);
    deptPickerTreeRef.value?.setCheckedKeys(deptPicker.checkedIds);
    return;
  }
  deptPicker.checkedIds = Array.from(checkedSet);
}

function toggleExpandAllDepts(expand) {
  const store = deptPickerTreeRef.value?.store;
  if (!store?.nodesMap) return;
  Object.values(store.nodesMap).forEach((treeNode) => {
    treeNode.expanded = expand;
  });
}

function clearDeptPickerSelection() {
  deptPicker.checkedIds = [];
  deptPickerTreeRef.value?.setCheckedKeys([]);
}

function removeDeptPickerId(id) {
  deptPicker.checkedIds = deptPicker.checkedIds.filter((item) => String(item) !== String(id));
  deptPickerTreeRef.value?.setCheckedKeys(deptPicker.checkedIds);
}

function confirmDeptPicker() {
  baseDialog.form.aclDeptIds = [...deptPicker.checkedIds];
  deptPicker.visible = false;
}

function removeSelectedDept(id) {
  baseDialog.form.aclDeptIds = baseDialog.form.aclDeptIds.filter((item) => String(item) !== String(id));
}

async function loadModelOptions() {
  modelLoading.value = true;
  try {
    const res = await listAiModels({ modelType: 'CHAT' });
    const list = Array.isArray(res.data) ? res.data : [];
    const enabledList = list.filter((m) => m.isEnabled !== 0);
    modelOptions.value = enabledList.length ? enabledList : list;
  } catch {
    modelOptions.value = [];
  } finally {
    modelLoading.value = false;
  }
}

async function loadOrgAndUserOptions() {
  try {
    const deptRes = await getDeptTree();
    deptTree.value = deptRes.data || [];
    deptDefaultExpandedKeys.value = (deptTree.value || []).map((n) => n.id).filter((id) => id != null);
    const map = {};
    indexDeptNames(deptTree.value, map);
    deptNameMap.value = map;
  } catch {
    deptTree.value = [];
  }
  try {
    const userRes = await getUserPage({ pageNum: 1, pageSize: 200 });
    userOptions.value = userRes.data?.records || [];
    const uMap = {};
    for (const u of userOptions.value) {
      uMap[u.id] = u.realName || u.username;
    }
    userNameMap.value = uMap;
  } catch {
    userOptions.value = [];
  }
}

async function saveBase() {
  try {
    await baseFormRef.value.validate();
  } catch {
    scrollToFirstFormError(baseFormRef.value);
    return;
  }
  await baseSubmit.run();
}

async function removeBase(row) {
  try {
    await confirmDanger({
      title: '删除知识库确认',
      targetName: row.name,
      impact: '删除后该知识库下分类与文档将不可恢复，请谨慎操作。'
    });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteKbBase(row.id);
  notifySuccess('已删除');
  loadBases();
}

function getBaseRowActions(row) {
  const actions = [
    { key: 'categories', label: '分类树', handler: () => openCategories(row) }
  ];
  if (hasPermission('kb:base:edit')) {
    actions.push(
      { key: 'edit', label: '编辑', handler: () => openBaseDialog(row) },
      { key: 'delete', label: '删除', danger: true, handler: () => removeBase(row) }
    );
  }
  return actions;
}

async function openCategories(row) {
  catDrawer.kbId = row.id;
  catDrawer.kbName = row.name;
  catDrawer.visible = true;
  await refreshCategories();
}

async function refreshCategories() {
  catDrawer.loading = true;
  try {
    const res = await getCategoryTree(catDrawer.kbId);
    catDrawer.tree = res.data || [];
  } finally {
    catDrawer.loading = false;
  }
}

function openCatDialog(parentId, row) {
  catDialog.id = row?.id || null;
  catDialog.form = {
    parentId: row ? row.parentId : parentId,
    name: row?.name || '',
    sortOrder: row?.sortOrder ?? 0
  };
  catDirty.resetBaseline(catDialog.form);
  catFormRef.value?.clearValidate();
  catDialog.visible = true;
}

function handleCloseCatDialog(done) {
  if (catSubmit.saving.value) return;
  catDirty.confirmDiscard(() => {
    if (typeof done === 'function') done();
    else catDialog.visible = false;
  });
}

async function saveCat() {
  try {
    await catFormRef.value.validate();
  } catch {
    scrollToFirstFormError(catFormRef.value);
    return;
  }
  await catSubmit.run();
}

async function removeCat(node) {
  try {
    await confirmDanger({
      title: '删除分类确认',
      targetName: node.name,
      impact: '存在子分类或文档时将被拒绝。'
    });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteCategory(node.id);
  notifySuccess('已删除');
  await refreshCategories();
}

useKeyboardShortcuts({
  enabled: () => baseDialog.visible || catDialog.visible,
  onSave: () => {
    if (catDialog.visible) saveCat();
    else if (baseDialog.visible) saveBase();
  },
  onEscape: () => {
    if (catDialog.visible) handleCloseCatDialog();
    else if (baseDialog.visible) handleCloseBaseDialog();
  }
});

onMounted(async () => {
  await Promise.all([loadOrgAndUserOptions(), loadModelOptions(), loadBases()]);
});
</script>

<style scoped>
.rag-config-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.kb-space-form :deep(.el-form-item__label) {
  white-space: nowrap;
}

.kb-space-divider :deep(.el-divider__text) {
  white-space: nowrap;
  font-size: 13px;
}

.cat-drawer-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.cat-filter-input {
  flex: 1;
  min-width: 0;
}

.cat-tree-card {
  padding: 8px;
  border-radius: 10px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
}

.cat-tree {
  background: transparent;
}

.cat-tree :deep(.el-tree-node__content) {
  height: 38px;
  border-radius: 8px;
  padding-right: 6px;
  transition: background-color var(--ai-motion-fast, 150ms) ease;
}

.cat-tree :deep(.el-tree-node__content:hover) {
  background: var(--ai-bg-hover);
}

.tree-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  min-width: 0;
}

.tree-node-info {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex: 1;
}

.tree-node-icon {
  font-size: 15px;
  color: var(--ai-color-primary);
  flex-shrink: 0;
}

.tree-node-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  color: var(--ai-text-primary);
}

.tree-node-count {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
  color: var(--ai-text-muted);
  background: var(--ai-bg-soft);
  flex-shrink: 0;
}

.tree-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

.dept-picker-field {
  box-sizing: border-box;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 3px 10px 3px 11px;
  border-radius: var(--el-border-radius-base, 4px);
  border: 1px solid var(--el-border-color);
  background: var(--el-fill-color-blank);
  min-height: 32px;
  line-height: 1.4;
  cursor: pointer;
  transition: border-color 0.2s ease;
}

.dept-picker-field:hover {
  border-color: var(--el-border-color-hover);
}

.dept-picker-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  flex: 1;
  min-width: 0;
  align-items: center;
  padding: 1px 0;
}

.dept-picker-placeholder {
  font-size: 13px;
  color: var(--el-text-color-placeholder);
  line-height: 24px;
}

.dept-picker-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  white-space: nowrap;
}

.dept-picker-mode-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 12px;
  margin-bottom: 12px;
  border-radius: 10px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  flex-wrap: wrap;
}

.dept-mode-switch {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  flex-shrink: 0;
}

.dept-mode-btn {
  appearance: none;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--el-text-color-regular);
  font-size: 13px;
  line-height: 1;
  padding: 7px 12px;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}

.dept-mode-btn:hover {
  color: var(--el-color-primary);
}

.dept-mode-btn.is-active {
  background: var(--el-color-primary);
  color: var(--ai-text-on-primary);
  font-weight: 500;
  box-shadow: var(--ai-shadow-card);
}

.dept-picker-mode-hint {
  font-size: 12px;
  color: var(--ai-text-muted);
}

.dept-picker-split {
  display: grid;
  grid-template-columns: 1.35fr 1fr;
  gap: 12px;
  height: 380px;
}

.dept-picker-pane {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  border-radius: 10px;
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-faint);
  overflow: hidden;
}

.dept-picker-pane--selected {
  background: var(--el-fill-color-blank);
}

.dept-picker-pane-header {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px 8px;
  border-bottom: 1px solid var(--ai-border-light);
  background: var(--el-fill-color-blank);
}

.dept-picker-pane-header--selected {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
}

.dept-picker-tree-tools {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
}

.dept-picker-selected-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.dept-picker-pane-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px;
}

.dept-picker-tree {
  background: transparent;
}

.dept-picker-tree :deep(.el-tree-node__content) {
  height: 34px;
  border-radius: 6px;
  padding-right: 6px;
  transition: background-color var(--ai-motion-fast, 150ms) ease;
}

.dept-picker-tree :deep(.el-tree-node__content:hover) {
  background: var(--ai-bg-hover);
}

.dept-tree-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-width: 0;
}

.dept-tree-node-main {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.dept-tree-icon {
  font-size: 14px;
  color: var(--ai-color-primary);
  flex-shrink: 0;
}

.dept-tree-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--ai-text-primary);
}

.dept-tree-children-count {
  font-size: 11px;
  color: var(--ai-text-muted);
  background: var(--ai-bg-soft);
  padding: 1px 6px;
  border-radius: 999px;
  flex-shrink: 0;
}

.dept-picker-empty {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: var(--ai-text-muted);
  font-size: 13px;
}

.dept-picker-empty-sub {
  font-size: 12px;
  opacity: 0.75;
}

.dept-selected-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.dept-selected-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 10px;
  border-radius: 8px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  transition: border-color var(--ai-motion-fast, 150ms) ease;
}

.dept-selected-item:hover {
  border-color: var(--ai-color-primary);
}

.dept-selected-item-name {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  font-size: 13px;
  color: var(--ai-text-primary);
}

.dept-selected-item-name span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dept-selected-remove {
  font-size: 16px;
  line-height: 1;
  color: var(--ai-text-muted);
  padding: 0 4px;
}

.dept-selected-remove:hover {
  color: var(--el-color-danger);
}

.model-option-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}

.model-option-meta {
  font-size: 12px;
  color: var(--ai-text-muted);
}

@media (max-width: 767.98px) {
  .rag-config-grid,
  .dept-picker-split {
    grid-template-columns: 1fr;
    height: auto;
  }
}
</style>
