<template>
  <div class="kb-doc-page tm-page">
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
            placeholder="全部"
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
          prop="fileType"
          label="类型"
          width="90"
        >
          <template #default="{ row }">
            {{ row.fileType || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          label="审批状态"
          width="110"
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
          width="180"
        >
          <template #default="{ row }">
            {{ formatDateTime(row.updatedAt) }}
          </template>
        </el-table-column>
        <el-table-column
          label="操作"
          width="320"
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
              v-if="hasPermission('kb:doc:edit') && isDocMutableStatus(row.approvalStatus)"
              link
              type="primary"
              @click="openDocDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="hasPermission('kb:doc:edit') && isDocMutableStatus(row.approvalStatus)"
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
        <el-button
          size="small"
          :icon="Plus"
          @click="openChunkDialog()"
        >
          手工新增
        </el-button>
      </div>
      <el-table
        v-loading="chunkDrawer.loading"
        :data="chunkDrawer.list"
        class="tm-table"
      >
        <el-table-column
          prop="pageNo"
          label="页码"
          width="76"
        >
          <template #default="{ row }">
            {{ row.pageNo ?? '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="content"
          label="切片内容"
          min-width="260"
          show-overflow-tooltip
        />
        <el-table-column
          v-if="hasPermission('kb:doc:edit') && isDocMutableStatus(chunkDrawer.status)"
          label="操作"
          width="120"
        >
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              @click="openChunkDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              link
              type="danger"
              @click="removeChunk(row)"
            >
              删除
            </el-button>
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
        label-width="110px"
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
            :rows="7"
            placeholder="粘贴文档正文或选择上方文本文件；若留空则对当前已有切片合并重切"
          />
        </el-form-item>
        <el-form-item label="切片大小(字符)">
          <el-input-number
            v-model="autoChunkDialog.form.chunkSize"
            :min="50"
            :max="4000"
            :step="50"
          />
        </el-form-item>
        <el-form-item label="上下文比例">
          <el-input-number
            v-model="autoChunkDialog.form.contextRatio"
            :min="0"
            :max="1"
            :step="0.05"
            :precision="2"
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

    <el-dialog
      v-model="chunkDialog.visible"
      :title="chunkDialog.id ? '编辑切片' : '新增切片'"
      width="500px"
    >
      <el-form
        ref="chunkFormRef"
        :model="chunkDialog.form"
        :rules="chunkRules"
        label-width="72px"
      >
        <el-form-item
          label="页码"
          prop="pageNo"
        >
          <el-input-number
            v-model="chunkDialog.form.pageNo"
            :min="1"
            :max="99999"
          />
        </el-form-item>
        <el-form-item
          label="内容"
          prop="content"
        >
          <el-input
            v-model="chunkDialog.form.content"
            type="textarea"
            :rows="5"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="chunkDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="chunkDialog.saving"
          @click="saveChunk"
        >
          保存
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
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, RefreshLeft, Search } from '@element-plus/icons-vue';
import {
  addChunk,
  autoChunkDocument,
  createDocument,
  deleteChunk,
  deleteDocument,
  getApprovalHistory,
  getCategoryTree,
  getChunkList,
  getDocumentPage,
  getKbBasePage,
  submitApproval,
  updateChunk,
  updateDocument
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { isDocMutableStatus, isEditableStatus, statusMeta } from '../utils/status';

const loading = ref(false);
const bases = ref([]);
const docs = ref([]);
const total = ref(0);
const query = reactive({ kbId: null, approvalStatus: '', keyword: '', pageNum: 1, pageSize: 10 });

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
const chunkFormRef = ref();
const chunkDialog = reactive({ visible: false, saving: false, id: null, form: { pageNo: 1, content: '' } });
const chunkRules = { content: [{ required: true, message: '请输入切片内容', trigger: 'blur' }] };
const autoChunkFormRef = ref();
const autoChunkDialog = reactive({
  visible: false,
  saving: false,
  form: { rawText: '', chunkSize: 500, contextRatio: 0.2 }
});
const historyDialog = reactive({ visible: false, list: [] });

async function loadBases() {
  const res = await getKbBasePage({ pageNum: 1, pageSize: 200 });
  bases.value = res.data?.records || [];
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
  query.pageNum = 1;
  loadDocs();
}

function resetQuery() {
  query.kbId = null;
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
    categoryId: row?.categoryId ?? null,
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
  autoChunkDialog.form = { rawText: '', chunkSize: 500, contextRatio: 0.2 };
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

function openChunkDialog(row) {
  chunkDialog.id = row?.id || null;
  chunkDialog.form = { pageNo: row?.pageNo ?? 1, content: row?.content || '' };
  chunkDialog.visible = true;
}

async function saveChunk() {
  await chunkFormRef.value.validate();
  chunkDialog.saving = true;
  try {
    if (chunkDialog.id) {
      await updateChunk(chunkDialog.id, chunkDialog.form);
    } else {
      await addChunk(chunkDrawer.docId, chunkDialog.form);
    }
    ElMessage.success('保存成功');
    chunkDialog.visible = false;
    await refreshChunks();
  } finally {
    chunkDialog.saving = false;
  }
}

async function removeChunk(row) {
  await ElMessageBox.confirm('确认删除该切片？', '提示', { type: 'warning' });
  await deleteChunk(row.id);
  ElMessage.success('已删除');
  await refreshChunks();
}

onMounted(async () => {
  await loadBases();
  await loadDocs();
});
</script>

<style scoped>
.toolbar, .drawer-toolbar { margin-bottom: 12px; }
.pagination-wrap { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
