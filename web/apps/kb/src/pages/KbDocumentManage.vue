<template>
  <div class="kb-doc-page tm-page">
    <div class="kb-doc-layout">
      <el-card
        shadow="never"
        class="kb-tree-panel tm-card ai-card-tech"
      >
        <div class="tree-panel-header">
          <span class="tree-panel-title">知识空间与分类</span>
          <el-button
            class="ai-btn-ghost"
            size="small"
            @click="selectAllSpaces"
          >
            全部
          </el-button>
        </div>
        <el-input
          v-model="treeKeyword"
          placeholder="过滤空间/分类"
          clearable
          size="small"
          class="tree-filter-input"
        />
        <el-skeleton
          v-if="treeLoading"
          :rows="5"
          animated
          class="ai-shimmer"
        />
        <el-tree
          v-else
          ref="spaceTreeRef"
          :data="spaceTreeNodes"
          node-key="nodeKey"
          default-expand-all
          highlight-current
          :expand-on-click-node="false"
          :filter-node-method="filterSpaceNode"
          :props="{ label: 'label', children: 'children' }"
          empty-text="暂无可见知识空间"
          @node-click="onTreeNodeClick"
        >
          <template #default="{ data }">
            <div class="tree-node-row">
              <el-icon class="tree-node-icon">
                <FolderOpened v-if="data.nodeType === 'space'" />
                <Document v-else />
              </el-icon>
              <span class="tree-node-label">{{ data.label }}</span>
            </div>
          </template>
        </el-tree>
      </el-card>

      <div class="kb-doc-main">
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
              <el-form-item label="状态">
                <el-select
                  v-model="query.approvalStatus"
                  placeholder="全部"
                  clearable
                  style="width: 130px"
                  @change="onSearch"
                >
                  <el-option
                    label="草稿"
                    value="DRAFT"
                  />
                  <el-option
                    label="待审批"
                    value="PENDING"
                  />
                  <el-option
                    label="已通过"
                    value="APPROVED"
                  />
                  <el-option
                    label="已驳回"
                    value="REJECTED"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="生命周期">
                <el-select
                  v-model="query.lifecycleStatus"
                  placeholder="全部"
                  clearable
                  style="width: 120px"
                  @change="onSearch"
                >
                  <el-option
                    label="现行有效"
                    value="ACTIVE"
                  />
                  <el-option
                    label="已归档"
                    value="ARCHIVED"
                  />
                  <el-option
                    label="已过期"
                    value="EXPIRED"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="标题">
                <el-input
                  v-model="query.keyword"
                  placeholder="文档标题"
                  clearable
                  style="width: 200px"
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
                  @click="resetQuery"
                >
                  重置
                </el-button>
              </el-form-item>
            </el-form>
            <el-button
              v-if="hasPermission('kb:doc:edit')"
              class="ai-btn-primary"
              :icon="Plus"
              @click="openDocDialog()"
            >
              新建文档
            </el-button>
          </div>
          <Transition name="ai-collapse">
            <div
              v-if="hasActiveFilters"
              class="ai-filter-chips filter-chips-row"
            >
              <span
                v-if="query.kbId"
                class="ai-filter-chip"
              >
                空间：{{ selectedKbName }}
                <el-button
                  link
                  size="small"
                  @click="clearKbFilter"
                >×</el-button>
              </span>
              <span
                v-if="query.approvalStatus"
                class="ai-filter-chip"
              >
                状态：{{ statusMeta(query.approvalStatus).label }}
                <el-button
                  link
                  size="small"
                  @click="clearStatusFilter"
                >×</el-button>
              </span>
              <span
                v-if="query.keyword"
                class="ai-filter-chip"
              >
                标题：{{ query.keyword }}
                <el-button
                  link
                  size="small"
                  @click="clearKeywordFilter"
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
              @click="loadDocs"
            >
              重试加载
            </el-button>
          </el-empty>
          <el-table
            v-else
            :data="docs"
            max-height="calc(100vh - 290px)"
            class="tm-table ai-table"
            :class="{ 'ai-table-refreshing': loading }"
          >
            <template #empty>
              <el-empty description="暂无符合条件的知识文档">
                <el-button
                  v-if="hasPermission('kb:doc:edit')"
                  class="ai-btn-primary"
                  @click="openDocDialog()"
                >
                  新建文档
                </el-button>
              </el-empty>
            </template>
            <el-table-column
              prop="title"
              label="文档标题"
              min-width="210"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <div class="doc-title-cell">
                  <el-tag
                    size="small"
                    effect="plain"
                    class="ai-kpi-num version-tag"
                    title="点击查看版本链"
                    @click.stop="openVersions(row)"
                  >
                    v{{ row.docVersion || 1 }}
                  </el-tag>
                  <span class="doc-title-text">{{ row.title }}</span>
                  <el-tag
                    v-if="row.lifecycleStatus && row.lifecycleStatus !== 'ACTIVE'"
                    size="small"
                    :type="row.lifecycleStatus === 'ARCHIVED' ? 'info' : 'danger'"
                  >
                    {{ row.lifecycleStatus === 'ARCHIVED' ? '已归档' : '已过期' }}
                  </el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column
              prop="deptName"
              label="所属组织"
              width="140"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                {{ row.deptName || '-' }}
              </template>
            </el-table-column>
            <el-table-column
              prop="fileType"
              label="类型"
              width="80"
            >
              <template #default="{ row }">
                {{ row.fileType || '-' }}
              </template>
            </el-table-column>
            <el-table-column
              label="审批状态"
              width="100"
              align="center"
            >
              <template #default="{ row }">
                <el-tag
                  :type="statusMeta(row.approvalStatus).tag"
                  size="small"
                >
                  {{ statusMeta(row.approvalStatus).label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="updatedAt"
              label="更新时间"
              width="175"
            >
              <template #default="{ row }">
                <span class="ai-kpi-num">{{ formatDateTime(row.updatedAt) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="380"
              fixed="right"
              align="center"
            >
              <template #default="{ row }">
                <div class="ai-table-actions">
                  <el-button
                    class="ai-btn-ghost"
                    @click="openChunks(row)"
                  >
                    切片
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:edit') && row.writable !== false && isDocMutableStatus(row.approvalStatus) && isDocLifecycleActive(row)"
                    class="ai-btn-ghost ai-btn-ghost--primary"
                    @click="openDocDialog(row)"
                  >
                    编辑
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:edit') && row.writable !== false && (!row.lifecycleStatus || row.lifecycleStatus === 'ACTIVE')"
                    class="ai-btn-ghost ai-btn-ghost--primary"
                    @click="openNewVersionDialog(row)"
                  >
                    上传新版
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:edit') && row.writable !== false && (!row.lifecycleStatus || row.lifecycleStatus === 'ACTIVE')"
                    class="ai-btn-ghost ai-btn-ghost--danger"
                    @click="archiveDoc(row)"
                  >
                    归档下线
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:edit') && isEditableStatus(row.approvalStatus)"
                    class="ai-btn-ghost ai-btn-ghost--primary"
                    @click="submitDoc(row)"
                  >
                    提交审批
                  </el-button>
                  <el-button
                    class="ai-btn-ghost"
                    @click="openHistory(row)"
                  >
                    审批记录
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:edit') && row.writable !== false && isDocMutableStatus(row.approvalStatus) && isDocLifecycleActive(row)"
                    class="ai-btn-ghost ai-btn-ghost--danger"
                    @click="removeDoc(row)"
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
              @change="loadDocs"
            />
          </div>
        </el-card>
      </div>
    </div>

    <el-dialog
      v-model="docDialog.visible"
      :title="docDialog.id ? '编辑文档' : '新建文档'"
      class="ai-dialog ai-dialog--md"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :before-close="handleCloseDocDialog"
    >
      <el-form
        ref="docFormRef"
        :model="docDialog.form"
        :rules="docRules"
        class="ai-form"
        label-width="84px"
      >
        <el-form-item
          v-if="!docDialog.id"
          label="知识库"
          prop="kbId"
        >
          <el-select
            v-model="docDialog.form.kbId"
            placeholder="请选择知识库"
            style="width: 100%"
            @change="loadFormCategories"
          >
            <el-option
              v-for="b in bases"
              :key="b.id"
              :label="b.name"
              :value="b.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="分类"
          prop="categoryId"
        >
          <el-tree-select
            v-model="docDialog.form.categoryId"
            :data="formCategories"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            check-strictly
            clearable
            placeholder="可选"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item
          label="标题"
          prop="title"
        >
          <el-input
            v-model="docDialog.form.title"
            maxlength="256"
            show-word-limit
          />
        </el-form-item>
        <el-form-item
          v-if="!docDialog.id"
          label="上传文件"
        >
          <div class="doc-upload-row">
            <input
              ref="createFileInput"
              type="file"
              accept=".txt,.md,.pdf,.doc,.docx"
              @change="onCreateFileChange"
            >
            <span
              v-if="docDialog.file"
              class="doc-upload-file"
            >{{ docDialog.file.name }}</span>
          </div>
        </el-form-item>
        <el-form-item
          label="文件类型"
          prop="fileType"
        >
          <el-input
            v-model="docDialog.form.fileType"
            placeholder="如 pdf / md / docx"
            maxlength="32"
          />
        </el-form-item>
        <el-form-item
          label="文件地址"
          prop="fileUrl"
        >
          <el-input
            v-model="docDialog.form.fileUrl"
            maxlength="1024"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          class="ai-btn-secondary"
          :disabled="docSubmit.saving.value"
          @click="handleCloseDocDialog()"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          :class="{ 'is-loading': docSubmit.saving.value }"
          :loading="docSubmit.saving.value"
          :disabled="docSubmit.saving.value || !docDirty.isDirty.value"
          @click="saveDoc"
        >
          {{ docSubmit.submitLabel.value }}
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="chunkDrawer.visible"
      :title="`切片列表 · ${chunkDrawer.docTitle}`"
      class="ai-drawer"
      size="600px"
    >
      <el-skeleton
        v-if="chunkDrawer.loading"
        :rows="5"
        animated
        class="ai-shimmer"
      />
      <el-table
        v-else
        :data="chunkDrawer.list"
        class="tm-table ai-table"
      >
        <el-table-column
          prop="pageNo"
          label="切片序号"
          width="88"
        >
          <template #default="{ row }">
            {{ row.pageNo ?? '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="content"
          label="核心切片内容"
          min-width="240"
          show-overflow-tooltip
        />
        <el-table-column
          label="窗口区间"
          width="120"
        >
          <template #default="{ row }">
            {{ row.windowStart != null && row.windowEnd != null ? `${row.windowStart} ~ ${row.windowEnd}` : '-' }}
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <ApprovalHistoryDialog
      v-model="historyDialog.visible"
      :records="historyDialog.list"
    />

    <el-drawer
      v-model="versionDrawer.visible"
      :title="`版本链 · ${versionDrawer.docTitle}`"
      class="ai-drawer"
      size="600px"
    >
      <el-skeleton
        v-if="versionDrawer.loading"
        :rows="5"
        animated
        class="ai-shimmer"
      />
      <el-table
        v-else
        :data="versionDrawer.list"
        class="tm-table ai-table"
      >
        <el-table-column
          label="版本号"
          width="90"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="row.id === versionDrawer.docId ? 'success' : 'info'"
            >
              v{{ row.docVersion || 1 }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="title"
          label="标题"
          min-width="160"
          show-overflow-tooltip
        />
        <el-table-column
          label="审批状态"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              :type="statusMeta(row.approvalStatus).tag"
              size="small"
            >
              {{ statusMeta(row.approvalStatus).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          label="生命周期"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              v-if="row.lifecycleStatus && row.lifecycleStatus !== 'ACTIVE'"
              :type="row.lifecycleStatus === 'ARCHIVED' ? 'info' : 'danger'"
              size="small"
            >
              {{ row.lifecycleStatus === 'ARCHIVED' ? '已归档' : '已过期' }}
            </el-tag>
            <span v-else>现行有效</span>
          </template>
        </el-table-column>
        <el-table-column
          prop="updatedAt"
          label="更新时间"
          width="160"
        >
          <template #default="{ row }">
            {{ formatDateTime(row.updatedAt) }}
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <el-dialog
      v-model="versionDialog.visible"
      title="上传新版文档（自动归档旧版并清理旧检索索引）"
      width="480px"
    >
      <el-form label-width="96px">
        <el-form-item label="新版标题">
          <el-input
            v-model="versionDialog.title"
            placeholder="留空沿用旧版标题"
          />
        </el-form-item>
        <el-form-item label="选择文件">
          <input
            type="file"
            accept=".txt,.md,.pdf,.doc,.docx"
            @change="onVersionFileChange"
          >
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button
          class="ai-btn-ghost"
          @click="versionDialog.visible = false"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          class="ai-btn-primary"
          :loading="versionDialog.saving"
          :disabled="!versionDialog.file"
          @click="submitNewVersion"
        >
          确认替换
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { Document, FolderOpened, Plus, RefreshLeft, Search } from '@element-plus/icons-vue';
import { consumeKbNavContext } from '../utils/navContext';
import {
  archiveDocument,
  createDocument,
  deleteDocument,
  getApprovalHistory,
  getCategoryTree,
  getChunkList,
  getDocumentPage,
  getDocVersions,
  getVisibleSpaceTree,
  submitApproval,
  updateDocument,
  uploadDocument,
  uploadNewDocVersion
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import {
  scrollToFirstFormError,
  useFormDirtyGuard,
  useFormSubmitFlow,
  useKeyboardShortcuts
} from '@web/shared/utils/formUX';
import { confirmDanger, notifyError, notifySuccess } from '@web/shared/utils/notify';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { isDocMutableStatus, isEditableStatus, statusMeta } from '../utils/status';

const firstLoading = ref(true);
const loading = ref(false);
const loadError = ref('');
const treeLoading = ref(false);
const spaceTreeRef = ref();
const treeKeyword = ref('');
const spaceTreeNodes = ref([]);
const bases = ref([]);
const docs = ref([]);
const total = ref(0);
const query = reactive({ kbId: null, categoryId: null, approvalStatus: '', lifecycleStatus: '', keyword: '', pageNum: 1, pageSize: 10 });

const hasActiveFilters = computed(() => Boolean(query.kbId || query.approvalStatus || query.lifecycleStatus || query.keyword));
const selectedKbName = computed(() => bases.value.find((b) => String(b.id) === String(query.kbId))?.name || `#${query.kbId}`);

const docFormRef = ref();
const createFileInput = ref();
const formCategories = ref([]);
const docDialog = reactive({
  visible: false,
  id: null,
  file: null,
  form: { kbId: null, categoryId: null, title: '', fileType: '', fileUrl: '' }
});
const docRules = {
  kbId: [{ required: true, message: '请选择知识库', trigger: 'change' }],
  title: [{ required: true, message: '请输入文档标题', trigger: 'blur' }]
};
const docDirty = useFormDirtyGuard(() => docDialog.form);
const docSubmit = useFormSubmitFlow({
  submit: () => (docDialog.id ? updateDocument(docDialog.id, docDialog.form) : createDocument(docDialog.form)),
  onSuccess: () => {
    notifySuccess('保存成功');
    loadDocs();
  },
  onError: (err) => {
    notifyError(err?.message || '保存失败，请检查输入');
  },
  close: () => {
    docDialog.visible = false;
  }
});

const chunkDrawer = reactive({ visible: false, loading: false, docId: null, docTitle: '', status: 'DRAFT', list: [] });
const historyDialog = reactive({ visible: false, list: [] });

watch(treeKeyword, (val) => {
  spaceTreeRef.value?.filter(val);
});

function filterSpaceNode(value, data) {
  if (!value) return true;
  return String(data.label || '').toLowerCase().includes(value.trim().toLowerCase());
}

function mapCategoryNodes(kbId, categories) {
  return (categories || []).map((c) => ({
    nodeKey: `cat-${c.id}`,
    nodeType: 'category',
    kbId,
    categoryId: c.id,
    label: c.name,
    children: mapCategoryNodes(kbId, c.children)
  }));
}

async function loadVisibleSpaceTree() {
  treeLoading.value = true;
  try {
    const res = await getVisibleSpaceTree();
    const list = res.data || [];
    bases.value = list.map((s) => ({ id: s.id, name: s.name }));
    spaceTreeNodes.value = list.map((s) => ({
      nodeKey: `space-${s.id}`,
      nodeType: 'space',
      kbId: s.id,
      categoryId: null,
      label: s.name,
      children: mapCategoryNodes(s.id, s.categories)
    }));
  } finally {
    treeLoading.value = false;
  }
}

function onTreeNodeClick(data) {
  query.kbId = data.kbId;
  query.categoryId = data.nodeType === 'category' ? data.categoryId : null;
  query.pageNum = 1;
  loadDocs();
}

function selectAllSpaces() {
  spaceTreeRef.value?.setCurrentKey(null);
  query.kbId = null;
  query.categoryId = null;
  query.pageNum = 1;
  loadDocs();
}

async function loadDocs() {
  loading.value = true;
  loadError.value = '';
  try {
    const res = await getDocumentPage(query);
    docs.value = res.data?.records || [];
    total.value = Number(res.data?.total || 0);
  } catch (err) {
    loadError.value = err?.message || '文档列表加载失败，请稍后重试';
  } finally {
    loading.value = false;
    firstLoading.value = false;
  }
}

function onSearch() {
  query.pageNum = 1;
  loadDocs();
}

function clearKbFilter() {
  spaceTreeRef.value?.setCurrentKey(null);
  query.kbId = null;
  query.categoryId = null;
  onSearch();
}

function clearStatusFilter() {
  query.approvalStatus = '';
  onSearch();
}

function clearKeywordFilter() {
  query.keyword = '';
  onSearch();
}

function resetQuery() {
  spaceTreeRef.value?.setCurrentKey(null);
  query.kbId = null;
  query.categoryId = null;
  query.approvalStatus = '';
  query.lifecycleStatus = '';
  query.keyword = '';
  query.pageNum = 1;
  loadDocs();
}

async function loadFormCategories(kbId) {
  if (!kbId) {
    formCategories.value = [];
    return;
  }
  const res = await getCategoryTree(kbId);
  formCategories.value = res.data || [];
}

async function openDocDialog(row) {
  docDialog.id = row?.id || null;
  docDialog.file = null;
  docDialog.form = {
    kbId: row?.kbId ?? query.kbId ?? null,
    categoryId: row?.categoryId ?? query.categoryId ?? null,
    title: row?.title || '',
    fileType: row?.fileType || '',
    fileUrl: row?.fileUrl || ''
  };
  await loadFormCategories(docDialog.form.kbId);
  docDirty.resetBaseline(docDialog.form);
  nextTick(() => { createFileInput.value && (createFileInput.value.value = ''); });
  docFormRef.value?.clearValidate();
  docDialog.visible = true;
}

function isDocLifecycleActive(row) {
  return !row.lifecycleStatus || row.lifecycleStatus === 'ACTIVE';
}

function onCreateFileChange(e) {
  const file = e.target?.files?.[0] || null;
  docDialog.file = file;
  if (!file) return;
  const name = file.name || '';
  const dot = name.lastIndexOf('.');
  if (dot > 0 && dot < name.length - 1) {
    docDialog.form.fileType = name.slice(dot + 1).toLowerCase();
  }
  const base = name.slice(0, dot > 0 ? dot : name.length).replace(/\.[^.]+$/, '');
  if (base && !docDialog.form.title?.trim()) {
    docDialog.form.title = base;
  }
}

async function saveDoc() {
  try {
    await docFormRef.value.validate();
  } catch {
    scrollToFirstFormError(docFormRef.value);
    return;
  }
  if (!docDialog.id && docDialog.file) {
    await saveDocByUpload();
    return;
  }
  await docSubmit.run();
}

async function saveDocByUpload() {
  if (!docDialog.form.kbId) {
    notifyError('请先选择知识库');
    return;
  }
  docSubmit.saving.value = true;
  try {
    const fd = new FormData();
    fd.append('file', docDialog.file);
    fd.append('kbId', String(docDialog.form.kbId));
    if (docDialog.form.categoryId) fd.append('categoryId', String(docDialog.form.categoryId));
    if (docDialog.form.title?.trim()) fd.append('title', docDialog.form.title.trim());
    await uploadDocument(fd);
    notifySuccess('文档已上传创建');
    docDialog.file = null;
    docDialog.visible = false;
    await loadDocs();
  } catch (err) {
    notifyError(err?.message || '上传失败，请检查文件');
  } finally {
    docSubmit.saving.value = false;
  }
}

function handleCloseDocDialog(done) {
  if (docSubmit.saving.value) return;
  docDirty.confirmDiscard(() => {
    if (typeof done === 'function') done();
    else docDialog.visible = false;
  });
}

async function removeDoc(row) {
  await confirmDanger({
    title: '删除文档确认',
    targetName: row.title,
    impact: '将同步删除该文档下的全部知识切片，不可恢复。'
  });
  await deleteDocument(row.id);
  notifySuccess('已删除');
  loadDocs();
}

async function submitDoc(row) {
  await submitApproval('DOC', row.id, '提交审批');
  notifySuccess('已提交审批');
  loadDocs();
}

async function openHistory(row) {
  const res = await getApprovalHistory('DOC', row.id);
  historyDialog.list = res.data || [];
  historyDialog.visible = true;
}

async function openChunks(row) {
  chunkDrawer.docId = row.id;
  chunkDrawer.docTitle = row.title;
  chunkDrawer.status = row.approvalStatus;
  chunkDrawer.visible = true;
  await refreshChunks();
}

async function refreshChunks() {
  chunkDrawer.loading = true;
  try {
    const res = await getChunkList(chunkDrawer.docId);
    chunkDrawer.list = res.data || [];
  } finally {
    chunkDrawer.loading = false;
  }
}

const versionDialog = reactive({
  visible: false,
  docId: null,
  title: '',
  file: null,
  saving: false
});

function openNewVersionDialog(row) {
  versionDialog.docId = row.id;
  versionDialog.title = row.title;
  versionDialog.file = null;
  versionDialog.visible = true;
}

function onVersionFileChange(e) {
  versionDialog.file = e.target?.files?.[0] || null;
}

async function submitNewVersion() {
  if (!versionDialog.file || !versionDialog.docId) return;
  versionDialog.saving = true;
  try {
    const fd = new FormData();
    fd.append('file', versionDialog.file);
    if (versionDialog.title?.trim()) fd.append('title', versionDialog.title.trim());
    await uploadNewDocVersion(versionDialog.docId, fd);
    notifySuccess('新版文档已上传，旧版已归档并清理旧检索索引');
    versionDialog.visible = false;
    await loadDocs();
  } finally {
    versionDialog.saving = false;
  }
}

async function archiveDoc(row) {
  await confirmDanger({
    title: '归档下线确认',
    targetName: row.title,
    impact: '归档后将同步移除 Milvus 向量与 ES 检索索引，并标记关联 Wiki 失效。'
  });
  await archiveDocument(row.id);
  notifySuccess('文档已归档下线');
  await loadDocs();
}

const versionDrawer = reactive({ visible: false, loading: false, docId: null, docTitle: '', list: [] });

async function openVersions(row) {
  versionDrawer.docId = row.id;
  versionDrawer.docTitle = row.title;
  versionDrawer.list = [];
  versionDrawer.visible = true;
  await refreshVersions(row.id);
}

async function refreshVersions(docId) {
  versionDrawer.loading = true;
  try {
    const res = await getDocVersions(docId);
    versionDrawer.list = res.data || [];
  } catch (err) {
    notifyError(err?.message || '版本链加载失败');
  } finally {
    versionDrawer.loading = false;
  }
}

useKeyboardShortcuts({
  enabled: () => docDialog.visible,
  onSave: () => saveDoc(),
  onEscape: () => handleCloseDocDialog()
});

onMounted(async () => {
  const nav = consumeKbNavContext('documents');
  if (nav?.kbId) query.kbId = String(nav.kbId);
  if (nav?.categoryId) query.categoryId = String(nav.categoryId);
  if (nav?.approvalStatus) query.approvalStatus = String(nav.approvalStatus);
  if (nav?.keyword) query.keyword = String(nav.keyword);
  await loadVisibleSpaceTree();
  await nextTick();
  const targetKey = query.categoryId
    ? `cat-${query.categoryId}`
    : query.kbId
      ? `space-${query.kbId}`
      : null;
  if (targetKey) {
    spaceTreeRef.value?.setCurrentKey(targetKey);
  }
  await loadDocs();
});
</script>

<style scoped>
.filter-chips-row { margin-top: 8px; }

.doc-title-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.version-tag {
  cursor: pointer;
  flex-shrink: 0;
}

.doc-upload-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.doc-upload-file {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc-title-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-doc-layout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.kb-tree-panel {
  width: 270px;
  flex-shrink: 0;
}

.tree-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.tree-panel-title {
  font-weight: 600;
  font-size: 14px;
}

.tree-filter-input {
  margin-bottom: 10px;
}

.tree-node-row {
  display: flex;
  align-items: center;
  gap: 6px;
  overflow: hidden;
}

.tree-node-icon {
  font-size: 14px;
  color: var(--el-color-primary);
  flex-shrink: 0;
}

.tree-node-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-doc-main {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1;
  min-width: 0;
}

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

.drawer-toolbar {
  margin-bottom: 12px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
