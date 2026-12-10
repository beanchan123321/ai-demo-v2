<template>
  <AiPageShell class="kb-doc-page">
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
        <AiLoadingState
          v-if="treeLoading"
          variant="list"
          :rows="5"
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
        <AiFilterBar
          :model="query"
          @search="onSearch"
          @reset="resetQuery"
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
          <template #actions>
            <el-button
              v-if="hasPermission('kb:doc:edit')"
              class="ai-btn-primary"
              :icon="Plus"
              @click="openDocDialog()"
            >
              新建文档
            </el-button>
          </template>
          <template
            v-if="hasActiveFilters"
            #chips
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
          </template>
        </AiFilterBar>

        <AiProTable
          v-model:page-num="query.pageNum"
          v-model:page-size="query.pageSize"
          :data="docs"
          :loading="loading"
          :first-loading="firstLoading"
          :load-error="loadError"
          :total="total"
          max-height="calc(100vh - 290px)"
          empty-text="暂无符合条件的知识文档"
          :row-actions="getDocRowActions"
          :actions-width="230"
          @retry="loadDocs"
          @page-change="loadDocs"
        >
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
            width="130"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.deptName || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            label="分享范围"
            width="130"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="row.shareType === 'SELECTED_DEPTS' && row.aclDeptIdList?.length ? 'success' : 'info'"
                effect="plain"
              >
                {{ formatDocShare(row) }}
              </el-tag>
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
            label="双速同步"
            width="180"
            align="center"
          >
            <template #default="{ row }">
              <div class="kb-dual-track-tags">
                <el-tag
                  :type="fastSyncMeta(row.syncStatus).tag"
                  size="small"
                  effect="plain"
                >
                  检索: {{ fastSyncMeta(row.syncStatus).label }}
                </el-tag>
                <el-tooltip
                  :disabled="!row.wikiErrorMsg"
                  :content="row.wikiErrorMsg || ''"
                  placement="top"
                >
                  <el-tag
                    :type="semanticSyncMeta(row.wikiStatus, row.graphStatus).tag"
                    size="small"
                    effect="plain"
                  >
                    语义: {{ semanticSyncMeta(row.wikiStatus, row.graphStatus).label }}
                  </el-tag>
                </el-tooltip>
              </div>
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
        </AiProTable>
      </div>
    </div>

    <el-drawer
      v-model="docDialog.visible"
      :title="docDialog.id ? '编辑文档' : '新建文档'"
      class="ai-drawer"
      size="680px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :before-close="handleCloseDocDialog"
    >
      <el-form
        ref="docFormRef"
        :model="docDialog.form"
        :rules="docRules"
        class="ai-form kb-doc-form"
        label-width="108px"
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
            @change="onDocSpaceChange"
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
          label="所属分类"
          prop="categoryId"
        >
          <el-tree-select
            v-model="docDialog.form.categoryId"
            :data="formCategories"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            check-strictly
            clearable
            placeholder="请选择所属分类"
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
          label="录入方式"
        >
          <div class="doc-mode-switch">
            <button
              type="button"
              class="doc-mode-btn"
              :class="{ 'is-active': docDialog.inputMode === 'file' }"
              @click="switchInputMode('file')"
            >
              上传附件
            </button>
            <button
              type="button"
              class="doc-mode-btn"
              :class="{ 'is-active': docDialog.inputMode === 'manual' }"
              @click="switchInputMode('manual')"
            >
              手工输入
            </button>
          </div>
        </el-form-item>
        <el-form-item
          v-if="!docDialog.id && docDialog.inputMode === 'file'"
          label="上传附件"
        >
          <div class="doc-upload-box">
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
            <div class="doc-upload-tip">
              支持 .txt、.md、.pdf、.doc、.docx 格式，单文件不超过 20MB
            </div>
          </div>
        </el-form-item>
        <el-form-item
          v-if="docDialog.inputMode === 'manual' || (docDialog.id && docDialog.form.contentText)"
          label="文档正文"
          prop="contentText"
        >
          <el-input
            v-model="docDialog.form.contentText"
            type="textarea"
            :rows="8"
            placeholder="请输入或粘贴文档正文（支持 Markdown，提交审批后自动切片并入库）"
          />
        </el-form-item>
        <el-form-item label="文档类型">
          <el-tag
            size="small"
            effect="plain"
          >
            {{ docDialog.form.fileType ? `${docDialog.form.fileType.toUpperCase()}（自动识别）` : '选择文件或输入正文后自动识别' }}
          </el-tag>
        </el-form-item>
        <el-form-item label="分享范围">
          <div class="doc-mode-switch">
            <button
              type="button"
              class="doc-mode-btn"
              :class="{ 'is-active': docDialog.form.shareType === 'SELF_DEPT' }"
              @click="onShareTypeChange('SELF_DEPT')"
            >
              仅本单位
            </button>
            <button
              type="button"
              class="doc-mode-btn"
              :class="{ 'is-active': docDialog.form.shareType === 'SELECTED_DEPTS' }"
              @click="onShareTypeChange('SELECTED_DEPTS')"
            >
              选择单位
            </button>
          </div>
        </el-form-item>
        <el-form-item
          v-if="docDialog.form.shareType === 'SELECTED_DEPTS'"
          label="分享单位"
        >
          <div
            class="dept-picker-field"
            @click="openDocDeptPicker"
          >
            <div class="dept-picker-tags">
              <template v-if="docDialog.form.aclDeptIds.length">
                <el-tag
                  v-for="deptId in docDialog.form.aclDeptIds"
                  :key="deptId"
                  size="small"
                  closable
                  @close.stop="removeDocSelectedDept(deptId)"
                >
                  {{ deptNameMap[deptId] || `#${deptId}` }}
                </el-tag>
              </template>
              <span
                v-else
                class="dept-picker-placeholder"
              >
                点击选择当前知识空间下允许查看的单位（其他单位仅可查看）
              </span>
            </div>
            <div class="dept-picker-actions">
              <el-button
                v-if="docDialog.form.aclDeptIds.length"
                size="small"
                link
                type="info"
                @click.stop="docDialog.form.aclDeptIds = []"
              >
                清空
              </el-button>
              <el-button
                size="small"
                link
                type="primary"
                @click.stop="openDocDeptPicker"
              >
                选择单位
              </el-button>
            </div>
          </div>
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
    </el-drawer>

    <el-dialog
      v-model="docDeptPicker.visible"
      title="选择分享单位"
      width="780px"
      class="ai-dialog"
      append-to-body
      :close-on-click-modal="false"
    >
      <div class="dept-picker-mode-bar">
        <div class="doc-mode-switch">
          <button
            type="button"
            class="doc-mode-btn"
            :class="{ 'is-active': docDeptPicker.mode === 'self' }"
            @click="docDeptPicker.mode = 'self'"
          >
            仅选当前单位
          </button>
          <button
            type="button"
            class="doc-mode-btn"
            :class="{ 'is-active': docDeptPicker.mode === 'subtree' }"
            @click="docDeptPicker.mode = 'subtree'"
          >
            当前单位及所有子单位
          </button>
        </div>
        <span class="dept-picker-mode-hint">
          {{ spaceAllowedDeptSet ? '仅展示当前知识空间授权范围内的单位（其他单位仅可查看）' : '当前空间租户内公开，可选择任意单位（其他单位仅可查看）' }}
        </span>
      </div>

      <div class="dept-picker-split">
        <div class="dept-picker-pane">
          <div class="dept-picker-pane-header">
            <el-input
              v-model="docDeptPicker.keyword"
              placeholder="搜索单位/部门名称…"
              clearable
              size="small"
              :prefix-icon="Search"
            />
            <div class="dept-picker-tree-tools">
              <el-button
                size="small"
                link
                @click="toggleExpandDocDepts(true)"
              >
                展开全部
              </el-button>
              <el-button
                size="small"
                link
                @click="toggleExpandDocDepts(false)"
              >
                收起全部
              </el-button>
            </div>
          </div>
          <div class="dept-picker-pane-body">
            <AiEmptyState
              v-if="!scopedDeptTree.length"
              description="当前知识空间暂无可选分享单位"
              compact
            />
            <el-tree
              v-else
              ref="docDeptPickerTreeRef"
              :data="scopedDeptTree"
              node-key="id"
              show-checkbox
              check-strictly
              :default-expanded-keys="deptDefaultExpandedKeys"
              :filter-node-method="filterDeptNode"
              :props="{ label: 'name', children: 'children', disabled: 'disabled' }"
              class="dept-picker-tree"
              @check="onDocDeptPickerCheck"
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
              已选分享单位
              <el-tag
                size="small"
                round
                type="primary"
              >
                {{ docDeptPicker.checkedIds.length }}
              </el-tag>
            </span>
            <el-button
              v-if="docDeptPicker.checkedIds.length"
              size="small"
              link
              type="danger"
              @click="clearDocDeptPickerSelection"
            >
              清空
            </el-button>
          </div>
          <div class="dept-picker-pane-body">
            <div
              v-if="!docDeptPicker.checkedIds.length"
              class="dept-picker-empty"
            >
              <span>暂未选择分享单位</span>
              <span class="dept-picker-empty-sub">未选将自动回退为「仅本单位」</span>
            </div>
            <div
              v-else
              class="dept-selected-list"
            >
              <div
                v-for="id in docDeptPicker.checkedIds"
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
                  @click="removeDocDeptPickerId(id)"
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
          @click="docDeptPicker.visible = false"
        >
          取消
        </el-button>
        <el-button
          class="ai-btn-primary"
          @click="confirmDocDeptPicker"
        >
          确定（{{ docDeptPicker.checkedIds.length }}）
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="chunkDrawer.visible"
      :title="`切片列表 · ${chunkDrawer.docTitle}`"
      class="ai-drawer"
      size="600px"
    >
      <AiLoadingState
        v-if="chunkDrawer.loading"
        variant="list"
        :rows="5"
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
      <AiLoadingState
        v-if="versionDrawer.loading"
        variant="list"
        :rows="5"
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

    <el-drawer
      v-model="versionDialog.visible"
      title="上传新版文档（自动归档旧版并清理旧检索索引）"
      class="ai-drawer"
      size="500px"
    >
      <el-form label-width="96px">
        <el-form-item label="新版标题">
          <el-input
            v-model="versionDialog.title"
            placeholder="留空沿用旧版标题"
          />
        </el-form-item>
        <el-form-item label="选择文件">
          <div class="doc-upload-box">
            <input
              type="file"
              accept=".txt,.md,.pdf,.doc,.docx"
              @change="onVersionFileChange"
            >
            <div class="doc-upload-tip">
              支持 .txt、.md、.pdf、.doc、.docx 格式，单文件不超过 20MB
            </div>
          </div>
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
    </el-drawer>
  </AiPageShell>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { Document, FolderOpened, OfficeBuilding, Plus, Search } from '@element-plus/icons-vue';
import { AiFilterBar, AiPageShell, AiProTable } from '@web/shared';
import { getDeptTree } from '@web/shared/src/api/department.js';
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
  retryDocSemantic,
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
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import AiLoadingState from '@web/shared/src/components/AiLoadingState.vue';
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

const MAX_FILE_BYTES = 20 * 1024 * 1024;
const ALLOWED_EXTS = new Set(['txt', 'md', 'pdf', 'doc', 'docx']);

const deptTree = ref([]);
const deptNameMap = ref({});
const deptDefaultExpandedKeys = ref([]);
const docDeptPickerTreeRef = ref();
const docDeptPicker = reactive({
  visible: false,
  keyword: '',
  mode: 'subtree',
  checkedIds: []
});

const docFormRef = ref();
const createFileInput = ref();
const formCategories = ref([]);
const docDialog = reactive({
  visible: false,
  id: null,
  inputMode: 'file',
  file: null,
  form: { kbId: null, categoryId: null, title: '', fileType: '', fileUrl: '', shareType: 'SELF_DEPT', aclDeptIds: [], contentText: '' }
});
const docRules = {
  kbId: [{ required: true, message: '请选择知识库', trigger: 'change' }],
  categoryId: [{ required: true, message: '请选择所属分类', trigger: 'change' }],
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

const selectedSpaceObj = computed(() => bases.value.find((b) => String(b.id) === String(docDialog.form.kbId)) || null);
const spaceAllowedDeptSet = computed(() => {
  const list = selectedSpaceObj.value?.aclDeptIdList || [];
  return list.length ? new Set(list.map((id) => String(id))) : null;
});
const scopedDeptTree = computed(() => {
  const allowed = spaceAllowedDeptSet.value;
  if (!allowed) return deptTree.value;
  return filterTreeByAllowed(deptTree.value, allowed);
});

function filterTreeByAllowed(nodes, allowedSet) {
  const out = [];
  for (const n of nodes || []) {
    const children = filterTreeByAllowed(n.children || [], allowedSet);
    const selfAllowed = allowedSet.has(String(n.id));
    if (selfAllowed || children.length) {
      out.push({ ...n, disabled: !selfAllowed, children });
    }
  }
  return out;
}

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
    bases.value = list.map((s) => ({
      id: s.id,
      name: s.name,
      aclDeptIdList: s.aclDeptIdList || []
    }));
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

async function onDocSpaceChange(kbId) {
  docDialog.form.categoryId = null;
  await loadFormCategories(kbId);
  const allowed = spaceAllowedDeptSet.value;
  if (allowed && docDialog.form.aclDeptIds?.length) {
    docDialog.form.aclDeptIds = docDialog.form.aclDeptIds.filter((id) => allowed.has(String(id)));
  }
}

function switchInputMode(mode) {
  docDialog.inputMode = mode;
  if (mode === 'manual') {
    docDialog.file = null;
    if (createFileInput.value) createFileInput.value.value = '';
    docDialog.form.fileType = 'md';
  } else {
    docDialog.form.contentText = '';
    docDialog.form.fileType = docDialog.file ? detectFileExt(docDialog.file.name) : '';
  }
}

function onShareTypeChange(type) {
  docDialog.form.shareType = type;
  if (type === 'SELF_DEPT') {
    docDialog.form.aclDeptIds = [];
  }
}

function detectFileExt(filename) {
  const name = filename || '';
  const dot = name.lastIndexOf('.');
  return dot > 0 && dot < name.length - 1 ? name.slice(dot + 1).toLowerCase() : 'txt';
}

function validateUploadFile(file) {
  if (!file) return false;
  const ext = detectFileExt(file.name);
  if (!ALLOWED_EXTS.has(ext)) {
    notifyError('仅支持 .txt、.md、.pdf、.doc、.docx 格式文件');
    return false;
  }
  if (file.size > MAX_FILE_BYTES) {
    notifyError('文件大小不能超过 20MB');
    return false;
  }
  return true;
}

function formatDocShare(row) {
  if (row.shareType === 'SELECTED_DEPTS' && row.aclDeptIdList?.length) {
    const names = row.aclDeptIdList.map((id) => deptNameMap.value[id] || `#${id}`);
    return names.length <= 2 ? names.join('、') : `${names.slice(0, 2).join('、')} 等${names.length}个单位`;
  }
  return '仅本单位';
}

function indexDeptNames(nodes, map) {
  for (const n of nodes || []) {
    if (n.id != null) map[n.id] = n.name;
    if (n.children?.length) indexDeptNames(n.children, map);
  }
}

function collectAllowedSubtreeIds(node, allowedSet, acc = []) {
  if (!node) return acc;
  if (node.id != null && (!allowedSet || allowedSet.has(String(node.id)))) {
    acc.push(node.id);
  }
  for (const child of node.children || []) {
    collectAllowedSubtreeIds(child, allowedSet, acc);
  }
  return acc;
}

watch(
  () => docDeptPicker.keyword,
  (val) => {
    docDeptPickerTreeRef.value?.filter(val);
  }
);

function filterDeptNode(value, data) {
  if (!value) return true;
  return String(data.name || '').toLowerCase().includes(value.trim().toLowerCase());
}

async function openDocDeptPicker() {
  if (!docDialog.form.kbId) {
    notifyError('请先选择知识库');
    return;
  }
  docDeptPicker.keyword = '';
  const allowed = spaceAllowedDeptSet.value;
  docDeptPicker.checkedIds = (docDialog.form.aclDeptIds || []).filter((id) => !allowed || allowed.has(String(id)));
  docDeptPicker.visible = true;
  await nextTick();
  docDeptPickerTreeRef.value?.setCheckedKeys(docDeptPicker.checkedIds);
}

function onDocDeptPickerCheck(node, checkedInfo) {
  const allowed = spaceAllowedDeptSet.value;
  const checkedSet = new Set(checkedInfo.checkedKeys || []);
  if (docDeptPicker.mode === 'subtree') {
    const subtreeIds = collectAllowedSubtreeIds(node, allowed);
    const isNowChecked = checkedSet.has(node.id);
    const nextSet = new Set(docDeptPicker.checkedIds);
    for (const id of subtreeIds) {
      if (isNowChecked) nextSet.add(id);
      else nextSet.delete(id);
    }
    docDeptPicker.checkedIds = Array.from(nextSet);
    docDeptPickerTreeRef.value?.setCheckedKeys(docDeptPicker.checkedIds);
    return;
  }
  docDeptPicker.checkedIds = Array.from(checkedSet).filter((id) => !allowed || allowed.has(String(id)));
}

function toggleExpandDocDepts(expand) {
  const store = docDeptPickerTreeRef.value?.store;
  if (!store?.nodesMap) return;
  Object.values(store.nodesMap).forEach((treeNode) => {
    treeNode.expanded = expand;
  });
}

function clearDocDeptPickerSelection() {
  docDeptPicker.checkedIds = [];
  docDeptPickerTreeRef.value?.setCheckedKeys([]);
}

function removeDocDeptPickerId(id) {
  docDeptPicker.checkedIds = docDeptPicker.checkedIds.filter((item) => String(item) !== String(id));
  docDeptPickerTreeRef.value?.setCheckedKeys(docDeptPicker.checkedIds);
}

function confirmDocDeptPicker() {
  docDialog.form.aclDeptIds = [...docDeptPicker.checkedIds];
  docDeptPicker.visible = false;
}

function removeDocSelectedDept(id) {
  docDialog.form.aclDeptIds = docDialog.form.aclDeptIds.filter((item) => String(item) !== String(id));
}

async function loadDeptOptions() {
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
}

async function openDocDialog(row) {
  docDialog.id = row?.id || null;
  docDialog.file = null;
  docDialog.inputMode = row?.contentText ? 'manual' : 'file';
  docDialog.form = {
    kbId: row?.kbId ?? query.kbId ?? null,
    categoryId: row?.categoryId ?? query.categoryId ?? null,
    title: row?.title || '',
    fileType: row?.fileType || '',
    fileUrl: row?.fileUrl || '',
    shareType: row?.shareType || 'SELF_DEPT',
    aclDeptIds: row?.aclDeptIdList ? [...row.aclDeptIdList] : [],
    contentText: row?.contentText || ''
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
  if (!file) {
    docDialog.file = null;
    docDialog.form.fileType = '';
    return;
  }
  if (!validateUploadFile(file)) {
    e.target.value = '';
    docDialog.file = null;
    docDialog.form.fileType = '';
    return;
  }
  docDialog.file = file;
  const ext = detectFileExt(file.name);
  docDialog.form.fileType = ext;
  const dot = file.name.lastIndexOf('.');
  const base = dot > 0 ? file.name.slice(0, dot) : file.name;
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
  if (!docDialog.id && docDialog.inputMode === 'file') {
    if (!docDialog.file) {
      notifyError('请选择要上传的附件，或切换为手工输入正文');
      return;
    }
    await saveDocByUpload();
    return;
  }
  if (docDialog.inputMode === 'manual' && !docDialog.form.contentText?.trim()) {
    notifyError('请输入文档正文内容');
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
    fd.append('shareType', docDialog.form.shareType || 'SELF_DEPT');
    if (docDialog.form.shareType === 'SELECTED_DEPTS' && docDialog.form.aclDeptIds?.length) {
      docDialog.form.aclDeptIds.forEach((id) => fd.append('aclDeptIds', String(id)));
    }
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
  try {
    await confirmDanger({
      title: '删除文档确认',
      targetName: row.title,
      impact: '将同步删除该文档下的全部知识切片，不可恢复。'
    });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteDocument(row.id);
  notifySuccess('已删除');
  loadDocs();
}

function getDocRowActions(row) {
  const actions = [
    { key: 'chunks', label: '切片', handler: () => openChunks(row) }
  ];
  const canEdit = hasPermission('kb:doc:edit') && row.writable !== false;
  if (canEdit && isDocMutableStatus(row.approvalStatus) && isDocLifecycleActive(row)) {
    actions.push({ key: 'edit', label: '编辑', handler: () => openDocDialog(row) });
  }
  if (canEdit && (!row.lifecycleStatus || row.lifecycleStatus === 'ACTIVE')) {
    actions.push(
      { key: 'newVersion', label: '上传新版', handler: () => openNewVersionDialog(row) },
      { key: 'archive', label: '归档下线', danger: true, handler: () => archiveDoc(row) }
    );
  }
  if (canEdit && isEditableStatus(row.approvalStatus)) {
    actions.push({ key: 'submit', label: '提交审批', handler: () => submitDoc(row) });
  }
  if (canEdit && (row.wikiStatus === 'FAILED' || row.graphStatus === 'FAILED' || row.wikiStatus === 'NONE' || row.graphStatus === 'NONE')) {
    actions.push({ key: 'retrySemantic', label: '重试语义加工', handler: () => retrySemantic(row) });
  }
  actions.push({ key: 'history', label: '审批记录', handler: () => openHistory(row) });
  if (canEdit && isDocMutableStatus(row.approvalStatus) && isDocLifecycleActive(row)) {
    actions.push({ key: 'delete', label: '删除', danger: true, handler: () => removeDoc(row) });
  }
  return actions;
}

async function submitDoc(row) {
  await submitApproval('DOC', row.id, '提交审批');
  notifySuccess('已提交审批');
  loadDocs();
}

function fastSyncMeta(syncStatus) {
  if (syncStatus === 'INDEXED' || syncStatus === 'SYNCED') return { label: '已索引', tag: 'success' };
  if (syncStatus === 'FAILED') return { label: '失败', tag: 'danger' };
  if (syncStatus === 'DELETING') return { label: '清理中', tag: 'warning' };
  return { label: '待索引', tag: 'info' };
}

function semanticSyncMeta(wikiStatus, graphStatus) {
  if (wikiStatus === 'FAILED' || graphStatus === 'FAILED') return { label: '失败', tag: 'danger' };
  if (wikiStatus === 'DRAFT_CONFLICT') return { label: '草稿待复核', tag: 'warning' };
  if (wikiStatus === 'SYNCED') return { label: '已同步', tag: 'success' };
  if (wikiStatus === 'SKIPPED' && graphStatus === 'SKIPPED') return { label: '已跳过', tag: 'info' };
  return { label: '待加工', tag: 'info' };
}

async function retrySemantic(row) {
  await retryDocSemantic(row.id);
  notifySuccess('已重新投递慢通道语义加工');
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
  const file = e.target?.files?.[0] || null;
  if (!file) {
    versionDialog.file = null;
    return;
  }
  if (!validateUploadFile(file)) {
    e.target.value = '';
    versionDialog.file = null;
    return;
  }
  versionDialog.file = file;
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
  try {
    await confirmDanger({
      title: '归档下线确认',
      targetName: row.title,
      impact: '归档后将同步移除 Milvus 向量与 ES 检索索引，并标记关联 Wiki 失效。'
    });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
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
  await Promise.all([loadVisibleSpaceTree(), loadDeptOptions()]);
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

.kb-doc-form :deep(.el-form-item__label) {
  white-space: nowrap;
}

.doc-mode-switch {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 3px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  flex-shrink: 0;
}

.doc-mode-btn {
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

.doc-mode-btn:hover {
  color: var(--el-color-primary);
}

.doc-mode-btn.is-active {
  background: var(--el-color-primary);
  color: var(--ai-text-on-primary);
  font-weight: 500;
  box-shadow: var(--ai-shadow-card);
}

.doc-upload-box {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.doc-upload-tip {
  font-size: 12px;
  color: var(--ai-text-muted);
  line-height: 1.4;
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

.kb-dual-track-tags {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

@media (max-width: 767.98px) {
  .kb-doc-layout {
    flex-direction: column;
    align-items: stretch;
  }
  .kb-tree-panel {
    width: 100%;
  }
  .dept-picker-split {
    grid-template-columns: 1fr;
    height: auto;
  }
}
</style>
