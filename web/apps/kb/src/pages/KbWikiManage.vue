<template>
  <AiPageShell class="kb-wiki-page">
    <AiFilterBar
      :model="query"
      @search="onSearch"
      @reset="onReset"
    >
      <el-form-item>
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
      </el-form-item>

      <el-form-item>
        <div class="ai-segmented">
          <button
            v-for="st in statusTabs"
            :key="st.value"
            type="button"
            class="ai-segmented__item"
            :class="{ 'is-active': query.tab === st.value }"
            @click="selectStatus(st.value)"
          >
            {{ st.label }}
          </button>
        </div>
      </el-form-item>

      <el-form-item>
        <el-input
          v-model="query.keyword"
          placeholder="搜索词条标题或别名"
          clearable
          style="width: 220px"
          @keyup.enter="onSearch"
        />
      </el-form-item>

      <template #actions>
        <el-button
          class="ai-btn-secondary ai-btn-refresh"
          :class="{ 'is-spinning': refreshSpinning }"
          :icon="Refresh"
          @click="onRefreshList"
        >
          刷新列表
        </el-button>
      </template>
    </AiFilterBar>

    <AiProTable
      v-model:page-num="query.pageNum"
      v-model:page-size="query.pageSize"
      :data="rows"
      :loading="loading"
      :first-loading="initialLoading"
      :total="total"
      empty-text="暂无符合条件的 LLM Wiki 词条"
      :row-actions="getWikiRowActions"
      :actions-width="120"
      border
      @row-dblclick="(row) => openDrawer(row.id)"
      @page-change="loadList"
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
        label="治理状态"
        width="136"
        align="center"
      >
        <template #default="{ row }">
          <div class="wiki-gov-cell">
            <el-tag
              size="small"
              :type="governanceTagType(row.governanceStatus)"
            >
              {{ governanceLabel(row.governanceStatus) }}
            </el-tag>
            <el-tag
              v-if="row.hasDraft"
              size="small"
              type="warning"
              effect="plain"
            >
              有草稿
            </el-tag>
          </div>
        </template>
      </el-table-column>

      <el-table-column
        label="维护模式"
        width="108"
        align="center"
      >
        <template #default="{ row }">
          <el-tag
            size="small"
            :type="row.sourceMode === 'HUMAN_LOCKED' ? 'danger' : 'info'"
            effect="plain"
          >
            {{ row.sourceMode === 'HUMAN_LOCKED' ? '人工锁定' : 'AI 自动' }}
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
    </AiProTable>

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
              :type="governanceTagType(drawer.detail.governanceStatus)"
            >
              {{ governanceLabel(drawer.detail.governanceStatus) }}
            </el-tag>
            <el-tag
              v-if="drawer.detail"
              size="small"
              :type="drawer.detail.sourceMode === 'HUMAN_LOCKED' ? 'danger' : 'info'"
              effect="plain"
            >
              {{ drawer.detail.sourceMode === 'HUMAN_LOCKED' ? '人工锁定' : 'AI 自动' }}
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

      <AiLoadingState
        v-if="drawer.loading"
        variant="list"
        :rows="10"
      />

      <template v-else-if="drawer.detail">
        <div
          v-if="drawer.detail.draftSummary || drawer.detail.conflictDetail"
          class="wiki-conflict-panel"
        >
          <el-alert
            type="warning"
            show-icon
            :closable="false"
            :title="drawer.detail.sourceMode === 'HUMAN_LOCKED' ? '当前词条已开启人工锁定，AI 新合成内容已暂存为待复核草稿' : '检测到与线上词条存在事实/规则冲突，已暂存为待复核草稿'"
            :description="drawer.detail.conflictDetail || '请对比当前线上版本与新合成草稿后决定是否采纳。'"
          />
          <div class="wiki-diff-grid">
            <div class="wiki-diff-pane">
              <div class="wiki-diff-pane__title">
                当前线上正文 (v{{ drawer.detail.version }})
              </div>
              <pre class="wiki-diff-pane__body">{{ drawer.detail.summary || '（空）' }}</pre>
            </div>
            <div class="wiki-diff-pane wiki-diff-pane--draft">
              <div class="wiki-diff-pane__title">
                待复核草稿（{{ drawer.detail.draftTitle || drawer.detail.title }}）
              </div>
              <pre class="wiki-diff-pane__body">{{ drawer.detail.draftSummary || '（空）' }}</pre>
            </div>
          </div>
          <div class="wiki-conflict-panel__actions">
            <el-button
              type="primary"
              class="ai-btn-primary"
              size="small"
              :loading="draftActionLoading"
              @click="onAcceptDraft"
            >
              采纳草稿生效
            </el-button>
            <el-button
              size="small"
              :loading="draftActionLoading"
              @click="onKeepCurrent"
            >
              保留原版
            </el-button>
          </div>
        </div>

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
          <AiEmptyState
            v-if="!drawer.detail.sourceDocs?.length"
            compact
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
              v-if="drawer.detail && canApproveWiki"
              :type="drawer.detail.sourceMode === 'HUMAN_LOCKED' ? 'warning' : 'default'"
              plain
              :loading="lockActionLoading"
              @click="onToggleLock"
            >
              {{ drawer.detail.sourceMode === 'HUMAN_LOCKED' ? '解除人工锁定' : '开启人工锁定' }}
            </el-button>
            <el-button
              v-if="drawer.detail?.approvalStatus === 'PENDING' && canApproveWiki"
              type="success"
              plain
              :loading="approving"
              @click="onApproveWiki(drawer.detail)"
            >
              审批通过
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
  </AiPageShell>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { consumeKbNavContext, setKbNavContext } from '../utils/navContext';
import {
  AiEmptyState,
  AiFilterBar,
  AiLoadingState,
  AiPageShell,
  AiProTable,
  formatDateTime,
  useFormDirtyGuard,
  useFormSubmitFlow,
  useRefreshSpin
} from '@web/shared';
import {
  acceptWikiDraft,
  approveBiz,
  getApprovalHistory,
  getVisibleSpaceTree,
  getWikiPageDetail,
  getWikiPageList,
  keepWikiCurrent,
  rejectBiz,
  submitWikiApproval,
  toggleWikiLock,
  updateWikiPage
} from '@web/shared/src/api/kb/index';
import { hasPermission } from '@web/shared/src/utils/permission';
import { notifySuccess } from '@web/shared/utils/notify';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';

const router = useRouter();

const statusTabs = [
  { label: '全部', value: '' },
  { label: '冲突待复核', value: 'DRAFT' },
  { label: '异常/过时', value: 'STALE_FAILED' },
  { label: '人工锁定', value: 'HUMAN_LOCKED' },
  { label: '全部生效', value: 'ACTIVE' }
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
  tab: '',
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
        tab: query.tab || undefined,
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
  query.tab = val;
  onSearch();
};

const canApproveWiki = computed(() => hasPermission('kb:doc:approve'));
const approving = ref(false);
const draftActionLoading = ref(false);
const lockActionLoading = ref(false);

const onAcceptDraft = async () => {
  if (!drawer.detail?.id) return;
  draftActionLoading.value = true;
  try {
    await acceptWikiDraft(drawer.detail.id);
    notifySuccess('已采纳草稿并同步生效');
    await openDrawer(drawer.detail.id);
    await loadList();
  } finally {
    draftActionLoading.value = false;
  }
};

const onKeepCurrent = async () => {
  if (!drawer.detail?.id) return;
  draftActionLoading.value = true;
  try {
    await keepWikiCurrent(drawer.detail.id);
    notifySuccess('已保留当前线上版本并清除待复核草稿');
    await openDrawer(drawer.detail.id);
    await loadList();
  } finally {
    draftActionLoading.value = false;
  }
};

const onToggleLock = async () => {
  if (!drawer.detail?.id) return;
  const nextLocked = drawer.detail.sourceMode !== 'HUMAN_LOCKED';
  lockActionLoading.value = true;
  try {
    await toggleWikiLock(drawer.detail.id, nextLocked);
    notifySuccess(nextLocked ? '已开启人工锁定（AI 增量更新将转为草稿待复核）' : '已解除人工锁定');
    await openDrawer(drawer.detail.id);
    await loadList();
  } finally {
    lockActionLoading.value = false;
  }
};

const onApproveWiki = async (row) => {
  await ElMessageBox.confirm(`确认审批通过并发布 Wiki 词条「${row.title}」？发布后将同步索引激活 Tier1 直达检索。`, '确认审批通过', { type: 'warning' });
  approving.value = true;
  try {
    await approveBiz('WIKI', row.id, 'Wiki 管理页审批通过并发布');
    notifySuccess('已审批通过并发布');
    await loadList();
    if (drawer.visible && drawer.detail?.id === row.id) {
      await openDrawer(row.id);
    }
  } finally {
    approving.value = false;
  }
};

const onRejectWiki = async (row) => {
  const { value } = await ElMessageBox.prompt(`请输入驳回「${row.title}」的意见`, '审批驳回', {
    inputPlaceholder: '必填，例如：内容不完整',
    inputValidator: (v) => (v && v.trim() ? true : '驳回必须填写意见')
  });
  await rejectBiz('WIKI', row.id, value.trim());
  notifySuccess('已驳回');
  await loadList();
};

const onSubmitWikiApproval = async (row) => {
  await submitWikiApproval(row.id, 'Wiki 管理页提交审批');
  notifySuccess('已提交审批');
  await loadList();
};

const getWikiRowActions = (row) => {
  const actions = [{ key: 'edit', label: '编辑详情', handler: () => openDrawer(row.id) }];
  if ((row.approvalStatus === 'DRAFT' || row.approvalStatus === 'REJECTED')) {
    actions.push({ key: 'submit', label: '提交审批', handler: () => onSubmitWikiApproval(row) });
  }
  if (row.approvalStatus === 'PENDING' && canApproveWiki.value) {
    actions.push({ key: 'approve', label: '审批通过', type: 'primary', handler: () => onApproveWiki(row) });
    actions.push({ key: 'reject', label: '驳回', type: 'danger', handler: () => onRejectWiki(row) });
  }
  return actions;
};

const onSearch = () => {
  query.pageNum = 1;
  loadList();
};

const onReset = () => {
  query.kbId = '';
  query.tab = '';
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

const governanceTagType = (status) => {
  if (status === 'ACTIVE') return 'success';
  if (status === 'DRAFT') return 'warning';
  if (status === 'STALE') return 'danger';
  return 'info';
};

const governanceLabel = (status) => {
  const map = { ACTIVE: '已生效', DRAFT: '冲突待复核', STALE: '已过时', ARCHIVED: '已归档' };
  return map[status] || '已生效';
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

.wiki-gov-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.wiki-conflict-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px;
  margin-bottom: 16px;
  border: 1px solid var(--el-color-warning-light-5);
  border-radius: 10px;
  background: var(--el-color-warning-light-9);
}

.wiki-diff-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.wiki-diff-pane {
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  background: #ffffff;
  overflow: hidden;
}

.wiki-diff-pane--draft {
  border-color: var(--el-color-warning-light-3);
}

.wiki-diff-pane__title {
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text-primary);
  background: var(--ai-bg-faint);
  border-bottom: 1px solid var(--ai-border-light);
}

.wiki-diff-pane__body {
  margin: 0;
  padding: 10px 12px;
  max-height: 220px;
  overflow: auto;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--ai-text-secondary);
}

.wiki-conflict-panel__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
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
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  overflow: hidden;
  background: var(--ai-bg-card);
}

.md-pane__bar {
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ai-text-secondary);
  border-bottom: 1px solid var(--ai-border-light);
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
  border-top: 1px solid var(--ai-border-light);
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
