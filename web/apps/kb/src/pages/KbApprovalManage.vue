<template>
  <div class="kb-approval-page tm-page">
    <el-card
      shadow="never"
      class="tm-card ai-card-tech"
    >
      <el-tabs
        v-model="activeTab"
        @tab-change="onTabChange"
      >
        <el-tab-pane
          label="文档审批"
          name="DOC"
        >
          <div
            v-if="docLoading && !docFirstLoading"
            class="ai-topbar-progress"
          />
          <el-form
            :inline="true"
            :model="docQuery"
            class="filter-bar filter-bar--form"
            @submit.prevent
          >
            <el-form-item label="审批状态">
              <el-select
                v-model="docQuery.approvalStatus"
                placeholder="全部"
                clearable
                style="width: 140px"
                @change="loadDocs"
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
                @keyup.enter="loadDocs"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                class="ai-btn-primary"
                :icon="Search"
                @click="loadDocs"
              >
                搜索
              </el-button>
              <el-button
                class="ai-btn-secondary"
                :icon="RefreshLeft"
                @click="resetDoc"
              >
                重置
              </el-button>
            </el-form-item>
          </el-form>

          <el-skeleton
            v-if="docFirstLoading"
            :rows="6"
            animated
            class="ai-shimmer"
          />
          <el-table
            v-else
            :data="docs"
            max-height="calc(100vh - 330px)"
            class="tm-table ai-table"
            :class="{ 'ai-table-refreshing': docLoading }"
          >
            <template #empty>
              <el-empty description="暂无待处理的文档审批" />
            </template>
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
                    @click="openHistory('DOC', row.id)"
                  >
                    审批记录
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:approve') && row.approvalStatus === 'PENDING'"
                    class="ai-btn-ghost ai-btn-ghost--primary"
                    @click="approveItem('DOC', row)"
                  >
                    通过
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:doc:approve') && row.approvalStatus === 'PENDING'"
                    class="ai-btn-ghost ai-btn-ghost--danger"
                    @click="rejectItem('DOC', row)"
                  >
                    驳回
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="docQuery.pageNum"
              v-model:page-size="docQuery.pageSize"
              :hide-on-single-page="false"
              :total="docTotal"
              :page-sizes="[10, 20, 50]"
              layout="total, sizes, prev, pager, next"
              @change="loadDocs"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane
          label="本体审批"
          name="ONTOLOGY"
        >
          <el-form
            :inline="true"
            class="filter-bar filter-bar--form"
            @submit.prevent
          >
            <el-form-item label="审批状态">
              <el-select
                v-model="ontStatus"
                placeholder="全部"
                clearable
                style="width: 140px"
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
            <el-form-item>
              <el-button
                class="ai-btn-secondary"
                :icon="RefreshLeft"
                @click="loadClasses"
              >
                刷新
              </el-button>
            </el-form-item>
          </el-form>

          <div
            v-if="ontLoading && !ontFirstLoading"
            class="ai-topbar-progress"
          />
          <el-skeleton
            v-if="ontFirstLoading"
            :rows="6"
            animated
            class="ai-shimmer"
          />
          <el-table
            v-else
            :data="pagedClasses"
            max-height="calc(100vh - 330px)"
            class="tm-table ai-table"
            :class="{ 'ai-table-refreshing': ontLoading }"
          >
            <template #empty>
              <el-empty description="暂无待处理的本体审批" />
            </template>
            <el-table-column
              prop="name"
              label="概念名称"
              min-width="180"
            />
            <el-table-column
              prop="code"
              label="编码"
              width="160"
            />
            <el-table-column
              prop="version"
              label="版本"
              width="80"
              align="center"
            />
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
              label="操作"
              width="230"
              fixed="right"
              align="center"
            >
              <template #default="{ row }">
                <div class="ai-table-actions">
                  <el-button
                    class="ai-btn-ghost"
                    @click="openHistory('ONTOLOGY', row.id)"
                  >
                    审批记录
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                    class="ai-btn-ghost ai-btn-ghost--primary"
                    @click="approveItem('ONTOLOGY', row)"
                  >
                    通过
                  </el-button>
                  <el-button
                    v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                    class="ai-btn-ghost ai-btn-ghost--danger"
                    @click="rejectItem('ONTOLOGY', row)"
                  >
                    驳回
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="ontQuery.pageNum"
              v-model:page-size="ontQuery.pageSize"
              :hide-on-single-page="false"
              :total="filteredClasses.length"
              :page-sizes="[10, 20, 50]"
              layout="total, sizes, prev, pager, next"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <ApprovalHistoryDialog
      v-model="historyDialog.visible"
      :records="historyDialog.list"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { RefreshLeft, Search } from '@element-plus/icons-vue';
import {
  approveBiz,
  getApprovalHistory,
  getDocumentPage,
  getOntClassTree,
  rejectBiz
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import { notifySuccess } from '@web/shared/utils/notify';
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { statusMeta } from '../utils/status';

const activeTab = ref('DOC');
const docFirstLoading = ref(true);
const docLoading = ref(false);
const docs = ref([]);
const docTotal = ref(0);
const docQuery = reactive({ approvalStatus: 'PENDING', keyword: '', pageNum: 1, pageSize: 10 });

const ontFirstLoading = ref(true);
const ontLoading = ref(false);
const ontStatus = ref('PENDING');
const ontQuery = reactive({ pageNum: 1, pageSize: 10 });
const allClasses = ref([]);
const filteredClasses = computed(() =>
  ontStatus.value ? allClasses.value.filter((c) => c.approvalStatus === ontStatus.value) : allClasses.value
);
const pagedClasses = computed(() => {
  const start = (ontQuery.pageNum - 1) * ontQuery.pageSize;
  return filteredClasses.value.slice(start, start + ontQuery.pageSize);
});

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

function resetDoc() {
  docQuery.approvalStatus = 'PENDING';
  docQuery.keyword = '';
  docQuery.pageNum = 1;
  loadDocs();
}

async function loadClasses() {
  ontLoading.value = true;
  try {
    const res = await getOntClassTree();
    const flat = [];
    const walk = (nodes) => {
      for (const n of nodes || []) {
        flat.push(n);
        if (n.children?.length) walk(n.children);
      }
    };
    walk(res.data || []);
    allClasses.value = flat;
  } finally {
    ontLoading.value = false;
    ontFirstLoading.value = false;
  }
}

function onTabChange(tab) {
  if (tab === 'DOC') loadDocs();
  else loadClasses();
}

async function approveItem(bizType, row) {
  await approveBiz(bizType, row.id, '审批通过');
  notifySuccess('已审批通过');
  if (bizType === 'DOC') loadDocs();
  else loadClasses();
}

async function rejectItem(bizType, row) {
  const { value } = await ElMessageBox.prompt('请输入驳回原因', '驳回审批', {
    inputValidator: (v) => (v && v.trim() ? true : '驳回意见不能为空'),
    closeOnClickModal: false
  });
  await rejectBiz(bizType, row.id, value);
  notifySuccess('已驳回');
  if (bizType === 'DOC') loadDocs();
  else loadClasses();
}

async function openHistory(bizType, bizId) {
  const res = await getApprovalHistory(bizType, bizId);
  historyDialog.list = res.data || [];
  historyDialog.visible = true;
}

onMounted(async () => {
  await loadDocs();
  await loadClasses();
});
</script>

<style scoped>
.kb-approval-page :deep(.el-tabs__header) {
  margin-bottom: 16px;
}

.kb-approval-page :deep(.filter-bar) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.kb-approval-page :deep(.filter-bar .el-form-item) {
  margin-right: 0;
  margin-bottom: 0;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
