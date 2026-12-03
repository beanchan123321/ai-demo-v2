<template>
  <AiPageShell class="kb-approval-page">
    <AiFilterBar
      :model="docQuery"
      @search="onSearch"
      @reset="resetDoc"
    >
      <el-form-item label="审批状态">
        <el-select
          v-model="docQuery.approvalStatus"
          placeholder="全部"
          clearable
          style="width: 140px"
          @change="onSearch"
        >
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
          <el-option
            label="草稿"
            value="DRAFT"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="标题">
        <el-input
          v-model="docQuery.keyword"
          placeholder="文档标题"
          clearable
          style="width: 200px"
          @keyup.enter="onSearch"
        />
      </el-form-item>
    </AiFilterBar>

    <AiProTable
      v-model:page-num="docQuery.pageNum"
      v-model:page-size="docQuery.pageSize"
      :data="docs"
      :loading="docLoading"
      :first-loading="docFirstLoading"
      :total="docTotal"
      empty-text="暂无待处理的文档审批"
      :row-actions="getDocRowActions"
      @page-change="loadDocs"
    >
      <el-table-column
        prop="title"
        label="文档标题"
        min-width="200"
        show-overflow-tooltip
      />
      <el-table-column
        prop="fileType"
        label="文件类型"
        width="100"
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
          <span class="ai-kpi-num">{{ formatDateTime(row.updatedAt) }}</span>
        </template>
      </el-table-column>
    </AiProTable>

    <ApprovalHistoryDialog
      v-model="historyDialog.visible"
      :records="historyDialog.list"
    />
  </AiPageShell>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { AiFilterBar, AiPageShell, AiProTable } from '@web/shared';
import {
  approveBiz,
  getApprovalHistory,
  getDocumentPage,
  rejectBiz
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import { notifySuccess } from '@web/shared/utils/notify';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { statusMeta } from '../utils/status';

const docFirstLoading = ref(true);
const docLoading = ref(false);
const docs = ref([]);
const docTotal = ref(0);
const docQuery = reactive({ approvalStatus: 'PENDING', keyword: '', pageNum: 1, pageSize: 10 });

const historyDialog = reactive({ visible: false, list: [] });

async function loadDocs() {
  docLoading.value = true;
  try {
    const res = await getDocumentPage(docQuery);
    docs.value = res.data?.records || [];
    docTotal.value = Number(res.data?.total || 0);
  } finally {
    docLoading.value = false;
    docFirstLoading.value = false;
  }
}

function onSearch() {
  docQuery.pageNum = 1;
  loadDocs();
}

function resetDoc() {
  docQuery.approvalStatus = 'PENDING';
  docQuery.keyword = '';
  docQuery.pageNum = 1;
  loadDocs();
}

async function approveItem(bizType, row) {
  await approveBiz(bizType, row.id, '审批通过');
  notifySuccess('已审批通过');
  loadDocs();
}

async function rejectItem(bizType, row) {
  let value;
  try {
    const res = await ElMessageBox.prompt('请输入驳回原因', '驳回审批', {
      inputValidator: (v) => (v && v.trim() ? true : '驳回意见不能为空'),
      closeOnClickModal: false
    });
    value = res.value;
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await rejectBiz(bizType, row.id, value);
  notifySuccess('已驳回');
  loadDocs();
}

async function openHistory(bizType, bizId) {
  const res = await getApprovalHistory(bizType, bizId);
  historyDialog.list = res.data || [];
  historyDialog.visible = true;
}

function getDocRowActions(row) {
  const actions = [
    { key: 'history', label: '审批记录', handler: () => openHistory('DOC', row.id) }
  ];
  if (hasPermission('kb:doc:approve') && row.approvalStatus === 'PENDING') {
    actions.push(
      { key: 'approve', label: '通过', handler: () => approveItem('DOC', row) },
      { key: 'reject', label: '驳回', danger: true, handler: () => rejectItem('DOC', row) }
    );
  }
  return actions;
}

onMounted(() => {
  loadDocs();
});
</script>
