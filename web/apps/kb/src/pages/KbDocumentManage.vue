<template>
  <div class="kb-doc-page tm-page">
    <div class="kb-doc-layout">
      <el-card
        shadow="never"
        class="kb-tree-panel tm-card"
      >
        <div class="tree-panel-header">
          <span class="tree-panel-title">知识空间与分类</span>
          <el-button
            link
            type="primary"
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
        <el-tree
          ref="spaceTreeRef"
          v-loading="treeLoading"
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
          class="search-card tm-card"
        >
          <el-form
            :inline="true"
            :model="query"
            class="filter-bar filter-bar--form"
            @submit.prevent
          >
            <el-form-item label="知识库">
              <el-select
                v-model="query.kbId"
                placeholder="全部可见空间"
                clearable
                style="width: 180px"
                @change="onKbFilterChange"
              >
                <el-option
                  v-for="b in bases"
                  :key="b.id"
                  :label="b.name"
                  :value="b.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select
                v-model="query.approvalStatus"
                placeholder="全部"
                clearable
                style="width: 130px"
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
            <el-form-item label="标题">
              <el-input
                v-model="query.keyword"
                placeholder="文档标题"
                clearable
                style="width: 200px"
                @keyup.enter="loadDocs"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                :icon="Search"
                @click="loadDocs"
              >
                搜索
              </el-button>
              <el-button
                :icon="RefreshLeft"
                @click="resetQuery"
              >
                重置
              </el-button>
            </el-form-item>
          </el-form>
        </el-card>

        <el-card
          shadow="never"
          class="table-card tm-card"
        >
          <div class="toolbar">
            <el-button
              v-if="hasPermission('kb:doc:edit')"
              type="primary"
              :icon="Plus"
              @click="openDocDialog()"
            >
              新建文档
            </el-button>
          </div>

          <el-table
            v-loading="loading"
            :data="docs"
            class="tm-table"
          >
            <el-table-column
              prop="title"
              label="文档标题"
              min-width="180"
              show-overflow-tooltip
            />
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
                {{ formatDateTime(row.updatedAt) }}
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="300"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  link
                  @click="openChunks(row)"
                >
                  切片
                </el-button>
                <el-button
                  link
                  @click="openHistory(row)"
                >
                  审批记录
                </el-button>
                <el-button
                  v-if="hasPermission('kb:doc:edit') && isEditableStatus(row.approvalStatus)"
                  link
                  type="primary"
                  @click="submitDoc(row)"
                >
                  提交
                </el-button>
                <el-button
                  v-if="hasPermission('kb:doc:edit') && row.writable !== false && isDocMutableStatus(row.approvalStatus)"
                  link
                  type="primary"
                  @click="openDocDialog(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="hasPermission('kb:doc:edit') && row.writable !== false && isDocMutableStatus(row.approvalStatus)"
                  link
                  type="danger"
                  @click="removeDoc(row)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="query.pageNum"
              v-model:page-size="query.pageSize"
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
      width="520px"
    >
      <el-form
        ref="docFormRef"
        :model="docDialog.form"
        :rules="docRules"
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
          />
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
        <el-button @click="docDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="docDialog.saving"
          @click="saveDoc"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="chunkDrawer.visible"
      :title="`切片列表 · ${chunkDrawer.docTitle}`"
      size="600px"
    >
      <div
        v-if="hasPermission('kb:doc:edit') && isDocMutableStatus(chunkDrawer.status)"
        class="drawer-toolbar"
      >
        <el-button
          type="primary"
          size="small"
          @click="openAutoChunkDialog()"
        >
          自动切片
        </el-button>
      </div>
      <el-table
        v-loading="chunkDrawer.loading"
        :data="chunkDrawer.list"
        class="tm-table"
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

    <el-dialog
      v-model="autoChunkDialog.visible"
      title="自动窗口切片"
      width="620px"
    >
      <el-form
        ref="autoChunkFormRef"
        :model="autoChunkDialog.form"
        label-width="100px"
      >
        <el-form-item label="导入文本文件">
          <input
            type="file"
            accept=".txt,.md,.csv,.json,.log"
            @change="onAutoChunkFileChange"
          >
        </el-form-item>
        <el-form-item label="文档正文">
          <el-input
            v-model="autoChunkDialog.form.rawText"
            type="textarea"
            :rows="8"
            placeholder="粘贴文档正文或选择上方文本文件，系统将按 Small-to-Big 策略全自动切片"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="autoChunkDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="autoChunkDialog.saving"
          @click="runAutoChunk"
        >
          开始自动切片
        </el-button>
      </template>
    </el-dialog>

    <ApprovalHistoryDialog
      v-model="historyDialog.visible"
      :records="historyDialog.list"
    />
  </div>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Document, FolderOpened, Plus, RefreshLeft, Search } from '@element-plus/icons-vue';
import {
  autoChunkDocument,
  createDocument,
  deleteDocument,
  getApprovalHistory,
  getCategoryTree,
  getChunkList,
  getDocumentPage,
  getVisibleSpaceTree,
  submitApproval,
  updateDocument
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { isDocMutableStatus, isEditableStatus, statusMeta } from '../utils/status';

const loading = ref(false);
const treeLoading = ref(false);
const spaceTreeRef = ref();
const treeKeyword = ref('');
const spaceTreeNodes = ref([]);
const bases = ref([]);
const docs = ref([]);
const total = ref(0);
const query = reactive({ kbId: null, categoryId: null, approvalStatus: '', keyword: '', pageNum: 1, pageSize: 10 });

const docFormRef = ref();
const formCategories = ref([]);
const docDialog = reactive({
  visible: false,
  saving: false,
  id: null,
  form: { kbId: null, categoryId: null, title: '', fileType: '', fileUrl: '' }
});
const docRules = {
  kbId: [{ required: true, message: '请选择知识库', trigger: 'change' }],
  title: [{ required: true, message: '请输入文档标题', trigger: 'blur' }]
};

const chunkDrawer = reactive({ visible: false, loading: false, docId: null, docTitle: '', status: 'DRAFT', list: [] });
const autoChunkFormRef = ref();
const autoChunkDialog = reactive({
  visible: false,
  saving: false,
  form: { rawText: '' }
});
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
  try {
    const res = await getDocumentPage(query);
    docs.value = res.data?.records || [];
    total.value = res.data?.total || 0;
  } finally {
    loading.value = false;
  }
}

function onKbFilterChange() {
  query.categoryId = null;
  query.pageNum = 1;
  loadDocs();
}

function resetQuery() {
  spaceTreeRef.value?.setCurrentKey(null);
  query.kbId = null;
  query.categoryId = null;
  query.approvalStatus = '';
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
  docDialog.form = {
    kbId: row?.kbId ?? query.kbId ?? null,
    categoryId: row?.categoryId ?? query.categoryId ?? null,
    title: row?.title || '',
    fileType: row?.fileType || '',
    fileUrl: row?.fileUrl || ''
  };
  await loadFormCategories(docDialog.form.kbId);
  docDialog.visible = true;
}

async function saveDoc() {
  await docFormRef.value.validate();
  docDialog.saving = true;
  try {
    if (docDialog.id) {
      await updateDocument(docDialog.id, docDialog.form);
    } else {
      await createDocument(docDialog.form);
    }
    ElMessage.success('保存成功');
    docDialog.visible = false;
    loadDocs();
  } finally {
    docDialog.saving = false;
  }
}

async function removeDoc(row) {
  await ElMessageBox.confirm(`确认删除文档「${row.title}」及其切片？`, '提示', { type: 'warning' });
  await deleteDocument(row.id);
  ElMessage.success('已删除');
  loadDocs();
}

async function submitDoc(row) {
  await submitApproval('DOC', row.id, '提交审批');
  ElMessage.success('已提交审批');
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

function openAutoChunkDialog() {
  autoChunkDialog.form = { rawText: '' };
  autoChunkDialog.visible = true;
}

function onAutoChunkFileChange(event) {
  const file = event.target?.files?.[0];
  if (!file) return;
  const reader = new FileReader();
  reader.onload = () => {
    autoChunkDialog.form.rawText = String(reader.result || '');
  };
  reader.readAsText(file, 'utf-8');
}

async function runAutoChunk() {
  autoChunkDialog.saving = true;
  try {
    const res = await autoChunkDocument(chunkDrawer.docId, autoChunkDialog.form);
    const count = res.data?.length ?? 0;
    ElMessage.success(`自动切片完成，共生成 ${count} 个切片`);
    autoChunkDialog.visible = false;
    await refreshChunks();
    await loadDocs();
  } finally {
    autoChunkDialog.saving = false;
  }
}

onMounted(async () => {
  await loadVisibleSpaceTree();
  await loadDocs();
});
</script>

<style scoped>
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
  flex: 1;
  min-width: 0;
}
.toolbar, .drawer-toolbar { margin-bottom: 12px; }
.pagination-wrap { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
