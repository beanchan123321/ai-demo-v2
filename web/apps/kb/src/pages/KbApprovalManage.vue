<template>
  <div class="kb-approval-page tm-page">
    <el-card
      shadow="never"
      class="tm-card"
    >
      <el-tabs
        v-model="activeTab"
        @tab-change="onTabChange"
      >
        <el-tab-pane
          label="文档审批"
          name="DOC"
        >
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
                type="primary"
                :icon="Search"
                @click="loadDocs"
              >
                搜索
              </el-button>
              <el-button
                :icon="RefreshLeft"
                @click="resetDoc"
              >
                重置
              </el-button>
            </el-form-item>
          </el-form>

          <el-table
            v-loading="docLoading"
            :data="docs"
            class="tm-table"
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
                {{ formatDateTime(row.updatedAt) }}
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="220"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  link
                  @click="openHistory('DOC', row.id)"
                >
                  审批记录
                </el-button>
                <el-button
                  v-if="hasPermission('kb:doc:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="primary"
                  @click="approveItem('DOC', row)"
                >
                  通过
                </el-button>
                <el-button
                  v-if="hasPermission('kb:doc:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="warning"
                  @click="rejectItem('DOC', row)"
                >
                  驳回
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-wrap">
            <el-pagination
              v-model:current-page="docQuery.pageNum"
              v-model:page-size="docQuery.pageSize"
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
                :icon="RefreshLeft"
                @click="loadClasses"
              >
                刷新
              </el-button>
            </el-form-item>
          </el-form>

          <el-table
            v-loading="ontLoading"
            :data="filteredClasses"
            class="tm-table"
          >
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
              width="220"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  link
                  @click="openHistory('ONTOLOGY', row.id)"
                >
                  审批记录
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="primary"
                  @click="approveItem('ONTOLOGY', row)"
                >
                  通过
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="warning"
                  @click="rejectItem('ONTOLOGY', row)"
                >
                  驳回
                </el-button>
              </template>
            </el-table-column>
          </el-table>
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
import { ElMessage, ElMessageBox } from 'element-plus';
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
import ApprovalHistoryDialog from '../components/ApprovalHistoryDialog.vue';
import { statusMeta } from '../utils/status';

const activeTab = ref('DOC');
const docLoading = ref(false);
const docs = ref([]);
const docTotal = ref(0);
const docQuery = reactive({ approvalStatus: 'PENDING', keyword: '', pageNum: 1, pageSize: 10 });

const ontLoading = ref(false);
const ontStatus = ref('PENDING');
const allClasses = ref([]);
const filteredClasses = computed(() =>
  ontStatus.value ? allClasses.value.filter((c) => c.approvalStatus === ontStatus.value) : allClasses.value
);

const historyDialog = reactive({ visible: false, list: [] });

async function loadDocs() {
  docLoading.value = true;
  try {
    const res = await getDocumentPage(docQuery);
    docs.value = res.data?.records || [];
    docTotal.value = res.data?.total || 0;
  } finally {
    docLoading.value = false;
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
  }
}

function onTabChange(tab) {
  if (tab === 'DOC') loadDocs();
  else loadClasses();
}

async function approveItem(bizType, row) {
  await approveBiz(bizType, row.id, '审批通过');
  ElMessage.success('已审批通过');
  if (bizType === 'DOC') loadDocs();
  else loadClasses();
}

async function rejectItem(bizType, row) {
  const { value } = await ElMessageBox.prompt('请输入驳回原因', '驳回审批', {
    inputValidator: (v) => (v && v.trim() ? true : '驳回意见不能为空')
  });
  await rejectBiz(bizType, row.id, value);
  ElMessage.success('已驳回');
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
.pagination-wrap { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
