<template>
  <div class="kb-space-page tm-page">
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="toolbar-row">
        <el-form
          :inline="true"
          :model="query"
          class="filter-bar filter-bar--form"
          @submit.prevent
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
          <el-form-item>
            <el-button
              class="ai-btn-primary"
              :icon="Search"
              @click="onSearch"
            >
              搜索
            </el-button>
            <el-button
              class="ai-btn-secondary"
              :icon="RefreshLeft"
              @click="resetSearch"
            >
              重置
            </el-button>
          </el-form-item>
        </el-form>
        <el-button
          v-if="hasPermission('kb:base:edit')"
          class="ai-btn-primary"
          :icon="Plus"
          @click="openBaseDialog()"
        >
          新建知识库
        </el-button>
      </div>
      <Transition name="ai-collapse">
        <div
          v-if="query.keyword"
          class="ai-filter-chips filter-chips-row"
        >
          <span class="ai-filter-chip">
            关键字：{{ query.keyword }}
            <el-button
              link
              size="small"
              @click="resetSearch"
            >×</el-button>
          </span>
        </div>
      </Transition>
    </el-card>

    <el-card
      shadow="never"
      class="table-card tm-card ai-card-tech"
    >
      <div
        v-if="loading && !firstLoading"
        class="ai-topbar-progress"
      />

      <el-skeleton
        v-if="firstLoading"
        :rows="6"
        animated
        class="ai-shimmer"
      />
      <el-empty
        v-else-if="loadError"
        :description="loadError"
      >
        <el-button
          class="ai-btn-primary"
          @click="loadBases"
        >
          重试加载
        </el-button>
      </el-empty>
      <el-table
        v-else
        :data="bases"
        max-height="calc(100vh - 280px)"
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
      >
        <template #empty>
          <el-empty description="暂无符合条件的知识库空间">
            <el-button
              v-if="hasPermission('kb:base:edit')"
              class="ai-btn-primary"
              @click="openBaseDialog()"
            >
              新建知识库
            </el-button>
          </el-empty>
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
        <el-table-column
          label="操作"
          width="230"
          fixed="right"
          align="center"
        >
          <template #default="{ row }">
            <div class="ai-table-actions">
              <el-button
                class="ai-btn-ghost"
                @click="openCategories(row)"
              >
                分类树
              </el-button>
              <el-button
                v-if="hasPermission('kb:base:edit')"
                class="ai-btn-ghost ai-btn-ghost--primary"
                @click="openBaseDialog(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="hasPermission('kb:base:edit')"
                class="ai-btn-ghost ai-btn-ghost--danger"
                @click="removeBase(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :hide-on-single-page="false"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @change="loadBases"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="baseDialog.visible"
      :title="baseDialog.id ? '编辑知识库' : '新建知识库'"
      class="ai-dialog ai-dialog--md"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :before-close="handleCloseBaseDialog"
    >
      <el-form
        ref="baseFormRef"
        :model="baseDialog.form"
        :rules="baseRules"
        class="ai-form"
        label-width="92px"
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
          <el-tree-select
            v-model="baseDialog.form.aclDeptIds"
            :data="deptTree"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            multiple
            check-strictly
            show-checkbox
            clearable
            filterable
            placeholder="留空不按组织限制"
            style="width: 100%"
          />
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
        <el-form-item
          label="访问角色"
          prop="aclRoles"
        >
          <el-input
            v-model="baseDialog.form.aclRoles"
            placeholder="可选，逗号分隔角色码"
            maxlength="512"
          />
        </el-form-item>
        <el-divider content-position="left">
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
        <div class="rag-config-grid">
          <el-form-item label="关联网关模型别名">
            <el-input
              v-model="baseDialog.form.ragModelLogicCode"
              placeholder="如 chat-fast"
              maxlength="64"
            />
          </el-form-item>
          <el-form-item label="启用 Rerank 精排">
            <el-switch v-model="baseDialog.form.ragRerankEnabled" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button
          class="ai-btn-secondary"
          :disabled="baseSubmit.saving.value"
          @click="handleCloseBaseDialog()"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          :class="{ 'is-loading': baseSubmit.saving.value }"
          :loading="baseSubmit.saving.value"
          :disabled="baseSubmit.saving.value || !baseDirty.isDirty.value"
          @click="saveBase"
        >
          {{ baseSubmit.submitLabel.value }}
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
      <el-skeleton
        v-if="catDrawer.loading"
        :rows="6"
        animated
        class="ai-shimmer"
      />
      <el-empty
        v-else-if="!catDrawer.tree.length"
        description="当前知识库暂无分类"
      >
        <el-button
          v-if="hasPermission('kb:base:edit')"
          class="ai-btn-primary"
          :icon="Plus"
          @click="openCatDialog(0)"
        >
          新增根分类
        </el-button>
      </el-empty>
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

    <el-dialog
      v-model="catDialog.visible"
      :title="catDialog.id ? '编辑分类' : '新增分类'"
      class="ai-dialog ai-dialog--sm"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :before-close="handleCloseCatDialog"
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
      <template #footer>
        <el-button
          class="ai-btn-secondary"
          :disabled="catSubmit.saving.value"
          @click="handleCloseCatDialog()"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          :class="{ 'is-loading': catSubmit.saving.value }"
          :loading="catSubmit.saving.value"
          :disabled="catSubmit.saving.value || !catDirty.isDirty.value"
          @click="saveCat"
        >
          {{ catSubmit.submitLabel.value }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue';
import { Document, FolderOpened, Plus, RefreshLeft, Search } from '@element-plus/icons-vue';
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

const firstLoading = ref(true);
const loading = ref(false);
const loadError = ref('');
const bases = ref([]);
const total = ref(0);
const deptTree = ref([]);
const deptNameMap = ref({});
const userOptions = ref([]);
const userNameMap = ref({});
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
    aclRoles: row?.aclRoles || '',
    aclDeptIds: row?.aclDeptIdList ? [...row.aclDeptIdList] : [],
    aclUserIds: row?.aclUserIdList ? [...row.aclUserIdList] : [],
    ragChunkSize: row?.ragChunkSize ?? 300,
    ragChunkOverlap: row?.ragChunkOverlap ?? 40,
    ragTopK: row?.ragTopK ?? 5,
    ragVectorWeight: row?.ragVectorWeight ?? 0.6,
    ragBm25Weight: row?.ragBm25Weight ?? 0.4,
    ragRerankEnabled: row?.ragRerankEnabled !== false,
    ragRerankThreshold: row?.ragRerankThreshold ?? 0.35,
    ragModelLogicCode: row?.ragModelLogicCode || 'chat-fast'
  };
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
  if (row.aclRoles) {
    parts.push(`角色: ${row.aclRoles}`);
  }
  return parts.length ? parts.join(' | ') : '租户内公开';
}

function indexDeptNames(nodes, map) {
  for (const n of nodes || []) {
    if (n.id != null) map[n.id] = n.name;
    if (n.children?.length) indexDeptNames(n.children, map);
  }
}

async function loadOrgAndUserOptions() {
  try {
    const deptRes = await getDeptTree();
    deptTree.value = deptRes.data || [];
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
  await confirmDanger({
    title: '删除知识库确认',
    targetName: row.name,
    impact: '删除后该知识库下分类与文档将不可恢复，请谨慎操作。'
  });
  await deleteKbBase(row.id);
  notifySuccess('已删除');
  loadBases();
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
  await confirmDanger({
    title: '删除分类确认',
    targetName: node.name,
    impact: '存在子分类或文档时将被拒绝。'
  });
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
  await Promise.all([loadOrgAndUserOptions(), loadBases()]);
});
</script>

<style scoped>
.toolbar-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar-row :deep(.el-form-item) {
  margin-bottom: 0;
}

.filter-chips-row { margin-top: 8px; }

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.rag-config-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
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
</style>
