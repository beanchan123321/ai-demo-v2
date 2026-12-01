<template>
  <div class="kb-wiki-page tm-page">
    <!-- 顶部筛选条 -->
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="wiki-toolbar">
        <div class="wiki-toolbar__left filter-bar">
          <el-select
            v-model="query.kbId"
            placeholder="全部可见空间"
            clearable
            style="width: 200px"
            @change="onSearch"
          >
            <el-option
              v-for="sp in spaceList"
              :key="String(sp.id)"
              :label="sp.name"
              :value="String(sp.id)"
            />
          </el-select>

          <div class="ai-segmented">
            <button
              v-for="st in statusTabs"
              :key="st.value"
              type="button"
              class="ai-segmented__item"
              :class="{ 'is-active': query.approvalStatus === st.value }"
              @click="selectStatus(st.value)"
            >
              {{ st.label }}
            </button>
          </div>

          <el-input
            v-model="query.keyword"
            placeholder="搜索词条标题或别名"
            clearable
            style="width: 220px"
            @keyup.enter="onSearch"
          />
          <div class="ai-filter-actions">
            <el-button
              class="ai-btn-primary"
              :icon="Search"
              @click="onSearch"
            >
              搜索
            </el-button>
            <el-button
              class="ai-btn-secondary"
              :icon="RefreshRight"
              @click="onReset"
            >
              重置
            </el-button>
          </div>
        </div>
        <div class="wiki-toolbar__right">
          <el-button
            class="ai-btn-secondary ai-btn-refresh"
            :class="{ 'is-spinning': refreshSpinning }"
            :icon="Refresh"
            @click="onRefreshList"
          >
            刷新列表
          </el-button>
        </div>
      </div>
    </el-card>

    <!-- 列表卡片 -->
    <el-card
      shadow="never"
      class="table-card tm-card ai-card-tech"
    >
      <div
        v-if="loading"
        class="ai-loading-bar"
      />
      <el-skeleton
        v-if="initialLoading"
        animated
        :rows="7"
        class="ai-shimmer"
      />
      <el-table
        v-else
        :data="rows"
        border
        class="ai-table"
        style="width: 100%"
        empty-text="暂无符合条件的 LLM Wiki 词条"
        @row-dblclick="(row) => openDrawer(row.id)"
      >
        <el-table-column
          prop="title"
          label="词条标题"
          min-width="200"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <div class="wiki-title-cell">
              <span class="wiki-title-cell__text">{{ row.title }}</span>
              <el-tag
                v-if="row.needReview"
                size="small"
                type="warning"
                effect="light"
              >
                待复核
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column
          prop="kbName"
          label="所属空间"
          width="150"
          show-overflow-tooltip
        />

        <el-table-column
          label="别名"
          min-width="180"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span>{{ row.aliases?.length ? row.aliases.join('、') : '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column
          label="版本"
          width="80"
          align="center"
        >
          <template #default="{ row }">
            <span class="ai-kpi-num">v{{ row.version ?? 1 }}</span>
          </template>
        </el-table-column>

        <el-table-column
          label="来源文档"
          width="96"
          align="center"
        >
          <template #default="{ row }">
            <span class="ai-kpi-num">{{ row.sourceDocCount ?? 0 }} 篇</span>
          </template>
        </el-table-column>

        <el-table-column
          label="审批状态"
          width="104"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="approvalTagType(row.approvalStatus)"
            >
              {{ approvalLabel(row.approvalStatus) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column
          label="更新时间"
          width="165"
          align="center"
        >
          <template #default="{ row }">
            <span class="ai-kpi-num">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column
          label="操作"
          width="120"
          fixed="right"
          align="center"
        >
          <template #default="{ row }">
            <div class="table-actions">
              <el-button
                class="ai-btn-ghost ai-btn-ghost--primary"
                size="small"
                @click="openDrawer(row.id)"
              >
                编辑详情
              </el-button>
            </div>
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
          @current-change="loadList"
          @size-change="onSearch"
        />
      </div>
    </el-card>

    <!-- 右侧词条详情与双栏 Markdown 编辑抽屉 -->
    <el-drawer
      v-model="drawer.visible"
      size="840px"
      class="ai-drawer wiki-drawer"
      :before-close="handleDrawerBeforeClose"
      @keydown="onDrawerKeydown"
    >
      <template #header>
        <div class="drawer-header">
          <div class="drawer-header__title">
            <span>{{ drawer.detail?.title || 'Wiki 词条详情' }}</span>
            <el-tag
              v-if="drawer.detail"
              size="small"
              :type="approvalTagType(drawer.detail.approvalStatus)"
            >
              {{ approvalLabel(drawer.detail.approvalStatus) }}
            </el-tag>
            <span
              v-if="drawer.detail"
              class="ai-kpi-num drawer-version"
            >
              v{{ drawer.detail.version }}
            </span>
          </div>
          <div class="ai-segmented">
            <button
              v-for="m in viewModes"
              :key="m.value"
              type="button"
              class="ai-segmented__item"
              :class="{ 'is-active': editorMode === m.value }"
              @click="editorMode = m.value"
            >
              {{ m.label }}
            </button>
          </div>
        </div>
      </template>

      <el-skeleton
        v-if="drawer.loading"
        animated
        :rows="10"
        class="ai-shimmer"
      />

      <template v-else-if="drawer.detail">
        <el-form
          ref="formRef"
          :model="form"
          :rules="formRules"
          label-position="top"
          class="wiki-form"
        >
          <div class="wiki-form__meta-grid">
            <el-form-item
              label="词条标题"
              prop="title"
            >
              <el-input
                v-model="form.title"
                maxlength="200"
                show-word-limit
                placeholder="请输入 Wiki 词条标题"
              />
            </el-form-item>

            <el-form-item label="别名（逗号分隔）">
              <el-input
                v-model="form.aliasesText"
                placeholder="例如：网关熔断, Gateway CircuitBreaker"
              />
            </el-form-item>
          </div>

          <el-form-item label="修订说明（Change Log）">
            <el-input
              v-model="form.lastChangeLog"
              maxlength="500"
              placeholder="简要说明本次人工修订内容"
            />
          </el-form-item>

          <el-form-item
            label="Markdown 正文（支持 Ctrl/Cmd + S 快捷保存）"
            prop="summary"
          >
            <div
              class="md-workbench"
              :class="`md-workbench--${editorMode}`"
            >
              <div
                v-if="editorMode !== 'preview'"
                class="md-pane md-pane--editor"
              >
                <div class="md-pane__bar">
                  Markdown 编辑
                </div>
                <el-input
                  v-model="form.summary"
                  type="textarea"
                  :rows="16"
                  resize="none"
                  placeholder="请输入结构化 Markdown 词条内容..."
                />
              </div>
              <div
                v-if="editorMode !== 'edit'"
                class="md-pane md-pane--preview"
              >
                <div class="md-pane__bar">
                  实时预览
                </div>
                <!-- eslint-disable vue/no-v-html -->
                <div
                  class="md-preview-body"
                  v-html="renderedMarkdown"
                />
                <!-- eslint-enable vue/no-v-html -->
              </div>
            </div>
          </el-form-item>
        </el-form>

        <!-- 来源文档溯源 -->
        <div class="source-docs-section">
          <div class="source-docs-section__header">
            <span>来源文档溯源（{{ drawer.detail.sourceDocs?.length || 0 }} 篇）</span>
            <el-button
              class="ai-btn-ghost"
              size="small"
              @click="openApprovalHistory(drawer.detail.id)"
            >
              查看审批记录
            </el-button>
          </div>
          <el-empty
            v-if="!drawer.detail.sourceDocs?.length"
            :image-size="48"
            description="暂无关联来源文档"
          />
          <div
            v-else
            class="source-docs-list"
          >
            <div
              v-for="doc in drawer.detail.sourceDocs"
              :key="String(doc.id)"
              class="source-doc-chip ai-card-tech"
              @click="goToSourceDoc(doc)"
            >
              <span class="source-doc-chip__title">{{ doc.title }}</span>
              <el-tag
                size="small"
                effect="plain"
              >
                {{ doc.fileType || 'DOC' }}
              </el-tag>
            </div>
          </div>
        </div>
      </template>

      <template #footer>
        <div class="drawer-footer drawer-footer--end">
          <div class="drawer-footer__right">
            <el-button @click="requestCloseDrawer">
              关闭
            </el-button>
            <el-button
              type="primary"
              class="ai-btn-primary ai-btn-lock"
              :loading="saving"
              @click="onSave"
            >
              {{ submitLabel === '保存' ? '保存修订' : submitLabel }}
            </el-button>
          </div>
        </div>
      </template>
    </el-drawer>

    <ApprovalHistoryDialog
      v-model="historyDialog.visible"
      :records="historyDialog.records"
    />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Refresh, RefreshRight, Search } from '@element-plus/icons-vue';
import { consumeKbNavContext, setKbNavContext } from '../utils/navContext';
import {
  formatDateTime,
  useFormDirtyGuard,
  useFormSubmitFlow,
  useRefreshSpin
} from '@web/shared';
import {
  getApprovalHistory,
  getVisibleSpaceTree,
  getWikiPageDetail,
  getWikiPageList,
  updateWikiPage
} from '@web/shared/src/api/kb/index';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';

const router = useRouter();

const statusTabs = [
  { label: '全部', value: '' },
  { label: '待审批', value: 'PENDING' },
  { label: '已发布', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '草稿', value: 'DRAFT' }
];

const viewModes = [
  { label: '双栏', value: 'split' },
  { label: '预览', value: 'preview' },
  { label: '编辑', value: 'edit' }
];

const spaceList = ref([]);
const rows = ref([]);
const total = ref(0);
const loading = ref(false);
const initialLoading = ref(true);

const query = reactive({
  kbId: '',
  approvalStatus: '',
  keyword: '',
  pageNum: 1,
  pageSize: 10
});

const drawer = reactive({
  visible: false,
  loading: false,
  detail: null
});

const editorMode = ref('split');
const formRef = ref(null);
const form = reactive({
  title: '',
  aliasesText: '',
  lastChangeLog: '',
  summary: ''
});

const formRules = {
  title: [{ required: true, message: '请输入词条标题', trigger: 'blur' }],
  summary: [{ required: true, message: '请输入 Markdown 正文', trigger: 'blur' }]
};

const historyDialog = reactive({
  visible: false,
  records: []
});

const { resetBaseline, confirmDiscard } = useFormDirtyGuard(
  () => ({
    title: form.title,
    aliasesText: form.aliasesText,
    lastChangeLog: form.lastChangeLog,
    summary: form.summary
  })
);

const { saving, submitLabel, run: runSaveSubmit } = useFormSubmitFlow({
  submit: async () => {
    const aliases = form.aliasesText
      .split(/[,，]/)
      .map((s) => s.trim())
      .filter(Boolean);
    const res = await updateWikiPage(drawer.detail.id, {
      title: form.title.trim(),
      aliases,
      lastChangeLog: form.lastChangeLog.trim() || '人工修订词条',
      summary: form.summary,
      version: drawer.detail.version
    });
    drawer.detail = res?.data || drawer.detail;
    resetBaseline();
    await loadList();
  }
});

let listAbort = null;

const escapeHtml = (str) =>
  String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');

const renderSafeMarkdown = (md) => {
  if (!md) return '<p class="md-empty">暂无内容</p>';
  const escaped = escapeHtml(md);
  const lines = escaped.split('\n');
  const html = [];
  let inCode = false;
  for (const line of lines) {
    if (line.startsWith('```')) {
      html.push(inCode ? '</code></pre>' : '<pre class="md-code"><code>');
      inCode = !inCode;
      continue;
    }
    if (inCode) {
      html.push(`${line}\n`);
      continue;
    }
    if (line.startsWith('### ')) {
      html.push(`<h3>${line.slice(4)}</h3>`);
    } else if (line.startsWith('## ')) {
      html.push(`<h2>${line.slice(3)}</h2>`);
    } else if (line.startsWith('# ')) {
      html.push(`<h1>${line.slice(2)}</h1>`);
    } else if (line.startsWith('- ') || line.startsWith('* ')) {
      html.push(`<li>${line.slice(2)}</li>`);
    } else if (!line.trim()) {
      html.push('<br/>');
    } else {
      const inline = line
        .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
        .replace(/`([^`]+)`/g, '<code>$1</code>');
      html.push(`<p>${inline}</p>`);
    }
  }
  if (inCode) html.push('</code></pre>');
  return html.join('');
};

const renderedMarkdown = computed(() => renderSafeMarkdown(form.summary));

const loadSpaces = async () => {
  try {
    const res = await getVisibleSpaceTree();
    spaceList.value = Array.isArray(res?.data) ? res.data : [];
  } catch {
    spaceList.value = [];
  }
};

const loadList = async () => {
  if (listAbort) listAbort.abort();
  listAbort = new AbortController();
  loading.value = true;
  try {
    const res = await getWikiPageList(
      {
        kbId: query.kbId || undefined,
        approvalStatus: query.approvalStatus || undefined,
        keyword: query.keyword?.trim() || undefined,
        pageNum: query.pageNum,
        pageSize: query.pageSize
      },
      { signal: listAbort.signal }
    );
    const data = res?.data || {};
    rows.value = data.records || [];
    total.value = Number(data.total || 0);
    initialLoading.value = false;
  } catch (err) {
    if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
      initialLoading.value = false;
    }
  } finally {
    loading.value = false;
  }
};

const { spinning: refreshSpinning, trigger: onRefreshList } = useRefreshSpin(loadList);

const selectStatus = (val) => {
  query.approvalStatus = val;
  onSearch();
};

const onSearch = () => {
  query.pageNum = 1;
  loadList();
};

const onReset = () => {
  query.kbId = '';
  query.approvalStatus = '';
  query.keyword = '';
  onSearch();
};

const openDrawer = async (id) => {
  drawer.visible = true;
  drawer.loading = true;
  drawer.detail = null;
  try {
    const res = await getWikiPageDetail(id);
    const detail = res?.data;
    drawer.detail = detail;
    form.title = detail?.title || '';
    form.aliasesText = Array.isArray(detail?.aliases) ? detail.aliases.join(', ') : '';
    form.lastChangeLog = detail?.lastChangeLog || '';
    form.summary = detail?.summary || '';
    resetBaseline();
  } finally {
    drawer.loading = false;
  }
};

const handleDrawerBeforeClose = (done) => {
  confirmDiscard(() => done());
};

const requestCloseDrawer = async () => {
  await confirmDiscard(() => {
    drawer.visible = false;
  });
};

const onSave = async () => {
  if (!drawer.detail || !formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;
  await runSaveSubmit();
};

const onDrawerKeydown = (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
    e.preventDefault();
    onSave();
  }
};

const openApprovalHistory = async (id) => {
  const res = await getApprovalHistory('WIKI', id);
  historyDialog.records = Array.isArray(res?.data) ? res.data : [];
  historyDialog.visible = true;
};

const goToSourceDoc = (doc) => {
  setKbNavContext('documents', {
    kbId: doc.kbId ? String(doc.kbId) : undefined,
    keyword: doc.title
  });
  router.push('/kb/documents');
};

const approvalTagType = (status) => {
  if (status === 'APPROVED') return 'success';
  if (status === 'PENDING') return 'warning';
  if (status === 'REJECTED') return 'danger';
  return 'info';
};

const approvalLabel = (status) => {
  const map = { DRAFT: '草稿', PENDING: '待审批', APPROVED: '已发布', REJECTED: '已驳回' };
  return map[status] || status || '-';
};

onMounted(() => {
  const nav = consumeKbNavContext('wiki');
  if (nav?.kbId) query.kbId = String(nav.kbId);
  loadSpaces();
  loadList();
  if (nav?.wikiId) {
    openDrawer(String(nav.wikiId));
  }
});

onBeforeUnmount(() => {
  if (listAbort) listAbort.abort();
});
</script>

<style scoped>
.kb-wiki-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.wiki-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.wiki-toolbar__left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.wiki-title-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.wiki-title-cell__text {
  font-weight: 500;
  color: var(--ai-text-primary);
}

.alias-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
}

.alias-more {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.table-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.drawer-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding-right: 12px;
}

.drawer-header__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.drawer-version {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.wiki-form__meta-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.md-workbench {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  width: 100%;
}

.md-workbench--edit,
.md-workbench--preview {
  grid-template-columns: 1fr;
}

.md-pane {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--ai-border-subtle);
  border-radius: 8px;
  overflow: hidden;
  background: var(--ai-bg-elevated);
}

.md-pane__bar {
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text-secondary);
  border-bottom: 1px solid var(--ai-border-subtle);
}

.md-preview-body {
  height: 352px;
  padding: 12px;
  overflow-y: auto;
  font-size: 13px;
  line-height: 1.65;
  color: var(--ai-text-primary);
}

.md-preview-body :deep(h1),
.md-preview-body :deep(h2),
.md-preview-body :deep(h3) {
  margin: 10px 0 6px;
  font-weight: 600;
}

.md-preview-body :deep(pre.md-code) {
  padding: 10px;
  border-radius: 6px;
  background: var(--ai-bg-subtle);
  overflow-x: auto;
}

.source-docs-section {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--ai-border-subtle);
}

.source-docs-section__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.source-docs-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.source-doc-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 8px;
  cursor: pointer;
}

.source-doc-chip__title {
  font-size: 12px;
  color: var(--ai-text-primary);
}

.drawer-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.drawer-footer--end {
  justify-content: flex-end;
}

.drawer-footer__right {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (width <= 768px) {
  .wiki-form__meta-grid,
  .md-workbench {
    grid-template-columns: 1fr;
  }
}
</style>
