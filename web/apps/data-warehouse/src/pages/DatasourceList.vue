守卫（无权限不允许打开弹窗；导入入口函数化）
调用和复制模式表单预填
数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination/操作列绿红链接）
<template>
  <div class="datasource-container tm-page">
    <!-- 搜索栏 -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form :model="searchForm" inline class="filter-bar filter-bar--form" @submit.prevent>
        <el-form-item label="数据源类型">
          <el-select filterable v-model="searchForm.type" placeholder="全部类型" clearable style="width: 140px">
            <el-option label="MySQL" value="mysql" />
            <el-option label="PostgreSQL" value="postgresql" />
            <el-option label="OpenGauss" value="opengauss" />
            <el-option label="Doris" value="doris" />
            <el-option label="API" value="api" />
            <el-option label="Excel" value="excel" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input
            v-model="searchForm.keyword"
            placeholder="搜索名称或描述"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格区域 -->
    <el-card class="table-card tm-card" shadow="never">
      <!-- 操作栏 -->
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('warehouse:datasource:manage')">
          <el-icon><Plus /></el-icon>新增数据源
        </el-button>
        <el-button @click="openExcelDialog" v-if="hasPermission('warehouse:datasource:manage')">
          <el-icon><Upload /></el-icon>Excel 导入
        </el-button>
      </div>

      <!-- 表格 -->
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="tableData"
        :loading="loading"
        title-prop="name"
        :status-prop="row => ({ label: row.status === 1 ? '正常' : '异常', type: row.status === 1 ? 'success' : 'danger' })"
        :fields="[
          { label: '类型', formatter: row => datasourceTypeLabel(row.type) },
          { label: '描述', prop: 'description' },
          { label: '创建时间', formatter: row => formatDateTime(row.createTime) }
        ]"
        :row-actions="getRowActions"
        :page-num="pageParams.pageNum"
        :page-size="pageParams.pageSize"
        :total="Number(total) || 0"
        @update:page-num="val => { pageParams.pageNum = val; handleCurrentChange(val); }"
      />
      <el-table v-else :data="tableData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }" table-layout="fixed">
        <template #empty>
          <AiEmptyState compact description="暂无数据源" />
        </template>
        <el-table-column prop="name" label="名称" width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="ds-name">
              <el-icon :class="`ds-type ds-type--${datasourceTypeTone(row.type)}`">
                <Coin
                  v-if="
                    row.type === 'mysql' ||
                    row.type === 'postgresql' ||
                    row.type === 'opengauss' ||
                    row.type === 'doris'
                  "
                />
                <Upload v-else-if="row.type === 'excel'" />
                <Link v-else />
              </el-icon>
              <span>{{ row.name }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="type" label="类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="datasourceTypeTagType(row.type)" size="small">
              {{ datasourceTypeLabel(row.type) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.status === 'success' ? 'success' : row.status === 'error' ? 'danger' : 'info'"
              size="small"
            >
              {{ row.status === 'success' ? '正常' : row.status === 'error' ? '异常' : '未知' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="createTime"
          label="创建时间"
          width="170"
          :formatter="row => formatDateTime(row.createTime)"
        />
        <el-table-column label="操作" :width="actionColumnWidth" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            <AiTableActions :actions="getRowActions(row)" />
          </template>
        </el-table-column>
      </el-table>

      
      <el-dialog v-model="detailVisible" :title="`引用关系 - ${detailData.name || ''}`" width="min(92vw, 720px)" class="ai-dialog">
        
        <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 4px">
          <el-divider content-position="left" style="flex: 1; margin: 0"
            >被以下数据集引用（{{ (refDatasets || []).length }}）</el-divider
          >
          <el-button size="small" :icon="Refresh" :loading="detailLoading" @click="loadDetail" style="margin-left: 8px"
            >更新</el-button>
        </div>
        <el-table :data="refDatasets" size="small" border max-height="260">
          <el-table-column type="index" label="#" width="50" />
          <el-table-column prop="name" label="数据集名称" min-width="180" show-overflow-tooltip />
          <el-table-column prop="createTime" label="创建时间" width="170" />
        </el-table>
        <el-empty v-if="!(refDatasets || []).length" description="暂无数据集引用该数据源" :image-size="50" />
      </el-dialog>

      <!-- 分页 -->
      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="pageParams.pageNum"
          v-model:page-size="pageParams.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="Number(total) || 0"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <!-- 新增/编辑弹窗 -->
    <DatasourceForm
      v-model="dialogVisible"
      :is-edit="isEdit"
      :is-copy="isCopy"
      :edit-data="currentRow"
      @success="fetchData"
    />

    <!-- 表浏览抽屉 -->
    <el-drawer v-model="tableDrawerVisible" title="数据表浏览" size="480px">
      <template #header>
        <div class="drawer-header">
          <span>数据表浏览</span>
          <el-tag size="small">{{ currentDsName }}</el-tag>
        </div>
      </template>
      <div v-loading="tablesLoading">
        
        
        <el-table :data="tablesData" border stripe size="small" max-height="45vh" @row-click="handleTableClick">
          <el-table-column prop="tableName" label="表名" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">{{
              currentDsType === 'api' ? row.comment || row.tableName : row.tableName
            }}</template>
          </el-table-column>
          <el-table-column prop="comment" label="注释" min-width="120" show-overflow-tooltip />
          <el-table-column label="操作" width="110" align="center">
            <template #default="{ row }">
              
              <el-button link type="primary" size="small" @click.stop="handleCreateDatasetFromTable(row)"
                >新建数据集</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <!-- 字段列表 -->
      <template v-if="selectedTable">
        <el-divider />
        <h4 style="margin-bottom: 12px">
          <el-icon><Grid /></el-icon> {{ selectedTable }} 字段
        </h4>
        
        <el-table :data="fieldsData" v-loading="fieldsLoading" border stripe size="small" max-height="30vh">
          <el-table-column prop="name" label="字段名" min-width="120" show-overflow-tooltip />
          <el-table-column prop="type" label="类型" width="120" />
          <el-table-column prop="comment" label="注释" min-width="140" show-overflow-tooltip />
        </el-table>
      </template>
    </el-drawer>

    <!-- Excel 导入弹窗 -->
    <el-drawer
      v-model="excelDialogVisible"
      title="Excel 文件导入" size="min(92vw, 500px)"
      destroy-on-close
      @closed="resetExcelForm"
     class="ai-drawer">
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 14px"
        title="Excel 首行为字段名（导入后成为数据集字段），第二行起为数据，列类型自动识别"
        description="不确定格式请先下载导入模板参照填写"
      />
      <el-form @submit.prevent :model="excelForm" label-width="100px" label-position="top">
        <el-form-item>
          
          <el-button :loading="templateDownloading" @click="handleDownloadTemplate">
            <el-icon><Download /></el-icon>下载导入模板
          </el-button>
        </el-form-item>
        <el-form-item label="数据集名称" required>
          <el-input v-model="excelForm.name" placeholder="如：2024年销售数据" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="所属分组">
          <el-tree-select
            v-model="excelForm.groupId"
            :data="groupTree"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="选择数据集分组（可选）"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="选择文件" required>
          <el-upload
            ref="excelUploadRef"
            :auto-upload="false"
            :limit="1"
            accept=".xlsx,.xls,.csv"
            :on-change="handleExcelFileChange"
            :on-remove="() => (excelForm.file = null)"
            drag
          >
            <el-icon class="excel-upload-icon"><Upload /></el-icon>
            <div style="margin-top: 8px">拖拽文件到此处，或 <em>点击选择</em></div>
            <template #tip>
              <div style="color: var(--ai-text-secondary); font-size: 12px">支持 .xlsx / .xls / .csv 格式，首行为表头</div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="excelDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="excelImporting" @click="handleExcelImport">导入</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router';
import { computed, ref, reactive, onMounted, onBeforeUnmount, watch } from 'vue';
import { Refresh, Plus, Coin, Link, Grid, Upload, Download } from '@element-plus/icons-vue';
import {
  getDatasourcePage,
  copyDatasource,
  deleteDatasource,
  validateDatasourceById,
  getDatasourceTables,
  getDatasourceTableFields,
  importExcel,
  downloadImportTemplate,
  getDatasetGroupTree,
  getDatasourceDetail
} from '@web/shared/src/api/warehouse';
import { ElMessageBox } from 'element-plus';
import { AiTableActions, AiMobileCardList, computeTableActionColumnWidth, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import { datasourceTypeLabel, datasourceTypeTagType, datasourceTypeTone } from '../utils/datasourceTypeMeta';

const actionColumnWidth = computed(() => computeTableActionColumnWidth(tableData.value, getRowActions));
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';

function getRowActions(row) {
  const hasTables = ['mysql', 'postgresql', 'opengauss', 'doris', 'api'].includes(row.type);
  return [
    {
      key: 'detail',
      label: '引用关系',
      loading: detailLoadingId.value === row.id,
      handler: () => handleDetail(row)
    },
    {
      key: 'tables',
      label: '数据表',
      visible: hasTables,
      handler: () => handleShowTables(row)
    },
    {
      key: 'edit',
      label: '编辑',
      tone: 'primary',
      visible: hasPermission('warehouse:datasource:manage'),
      handler: () => handleEdit(row)
    },
    {
      key: 'copy',
      label: '复制',
      tone: 'primary',
      visible: hasPermission('warehouse:datasource:manage'),
      loading: copyingId.value === row.id,
      disabled: testingId.value === row.id || deletingId.value === row.id,
      handler: () => handleCopy(row)
    },
    {
      key: 'validate',
      label: '测试',
      tone: 'primary',
      visible: hasPermission('warehouse:datasource:manage'),
      loading: testingId.value === row.id,
      disabled: copyingId.value === row.id || deletingId.value === row.id,
      handler: () => handleValidate(row)
    },
    {
      key: 'delete',
      label: '删除',
      danger: true,
      visible: hasPermission('warehouse:datasource:manage'),
      loading: deletingId.value === row.id,
      disabled: copyingId.value === row.id || testingId.value === row.id,
      handler: () => handleDelete(row)
    }
  ];
}
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import DatasourceForm from './components/DatasourceForm.vue';

// 搜索
const searchForm = reactive({
  type: undefined,
  keyword: ''
});

// 分页
const pageParams = reactive({
  pageNum: 1,
  pageSize: 10
});
const total = ref(0);

// 表格
const tableData = ref([]);
const loading = ref(false);

// 弹窗
const dialogVisible = ref(false);
const isEdit = ref(false);
const isCopy = ref(false);
const currentRow = ref(null);
const router = useRouter();

// 表浏览
const tableDrawerVisible = ref(false);
const tablesLoading = ref(false);
const tablesData = ref([]);
const fieldsLoading = ref(false);
const fieldsData = ref([]);
const selectedTable = ref(null);
const currentDsName = ref('');
const currentDsId = ref(null);
const currentDsType = ref('');

// 加载数据
const fetchData = async () => {
  loading.value = true;
  try {
    const params = {
      pageNum: pageParams.pageNum,
      pageSize: pageParams.pageSize,
      type: searchForm.type || undefined,
      keyword: searchForm.keyword || undefined
    };
    const res = await getDatasourcePage(params);
    tableData.value = res.data?.records || res.data?.list || [];
    total.value = Number(res.data?.total) || 0;
  } catch (e) {
    console.error('Failed to fetch datasource list', e);
  } finally {
    loading.value = false;
  }
};

// 搜索
const handleSearch = () => {
  pageParams.pageNum = 1;
  fetchData();
};

let filterTimer = null;
watch(
  () => ({ ...searchForm }),
  () => {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(() => {
      pageParams.pageNum = 1;
      fetchData();
    }, 300);
  },
  { deep: true }
);

onBeforeUnmount(() => {
  clearTimeout(filterTimer);
});

// 分页
const handleCurrentChange = val => {
  pageParams.pageNum = val;
  fetchData();
};

const handleSizeChange = val => {
  pageParams.pageSize = val;
  pageParams.pageNum = 1;
  fetchData();
};

// 新增
const handleAdd = () => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  isEdit.value = false;
  isCopy.value = false;
  currentRow.value = null;
  dialogVisible.value = true;
};

// 编辑
// PRG-08 复制进行中按行 id 记录：触发按钮自带行级转圈，同组写操作按钮互斥禁点
const copyingId = ref(null);
const testingId = ref(null);
const deletingId = ref(null);

const handleCopy = async row => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  if (copyingId.value) return;
  copyingId.value = row.id;
  try {
    await copyDatasource(row.id);
    notifySuccess('复制成功，如需改名请在列表中编辑副本');
    fetchData();
  } catch (e) {
    console.error(e);
    notifyError('复制失败');
  } finally {
    copyingId.value = null;
  }
};

const handleEdit = row => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  isEdit.value = true;
  isCopy.value = false;
  currentRow.value = { ...row };
  dialogVisible.value = true;
};

// 数据源详情
const detailVisible = ref(false);
const detailData = ref({});
const refDatasets = ref([]);
const detailLoading = ref(false);
/** 正在加载引用关系的行 id：行按钮只让被点击的那一行转圈（原布尔会让所有行同时转，OCR medium） */
const detailLoadingId = ref(null);
const detailRow = ref(null);
// 弹窗内「更新」按钮复用
const loadDetail = async () => {
  if (!detailRow.value?.id) return;
  detailLoading.value = true;
  detailLoadingId.value = detailRow.value.id;
  try {
    const res = await getDatasourceDetail(detailRow.value.id);
    detailData.value = res.data || {};
    refDatasets.value = (res.data && res.data.datasets) || [];
  } catch (e) {
    console.error('加载数据源详情失败:', e);
  } finally {
    detailLoading.value = false;
    detailLoadingId.value = null;
  }
};
const handleDetail = row => {
  detailRow.value = row;
  detailData.value = { name: row.name };
  refDatasets.value = [];
  detailVisible.value = true;
  loadDetail();
};

// 删除
const handleDelete = row => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  ElMessageBox.confirm(`确定删除该数据源吗？删除后不可恢复`, `删除数据源「${row.name}」`, {
    confirmButtonText: '确定删除',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      deletingId.value = row.id;
      try {
        await deleteDatasource(row.id);
        notifySuccess('删除成功');
        fetchData();
      } catch (e) {
        console.error('Delete failed', e);
      } finally {
        deletingId.value = null;
      }
    })
    .catch(() => {});
};

// 测试连接
const handleValidate = async row => {
  if (testingId.value) return;
  testingId.value = row.id;
  try {
    const res = await validateDatasourceById(row.id);
    const result = res.data;
    if (result && result.success) {
      notifySuccess(`连接成功${result.version ? '（' + result.version + '）' : ''}`);
    } else {
      notifyError(result?.message || '连接失败');
    }
  } catch (e) {
    console.warn('[datasource] 数据源连接测试失败', e);
    // 连接测试失败仅提示（拦截器已输出错误详情），行级 testing 状态由 finally 复位
    notifyError('连接测试失败');
  } finally {
    testingId.value = null;
  }
};

// 浏览表
const handleShowTables = async row => {
  currentDsId.value = row.id;
  currentDsName.value = row.name;
  currentDsType.value = row.type || '';
  selectedTable.value = null;
  fieldsData.value = [];
  tableDrawerVisible.value = true;
  tablesLoading.value = true;
  try {
    const res = await getDatasourceTables(row.id);
    tablesData.value = res.data || [];
  } catch (e) {
    console.warn('[datasource] 数据源表列表加载失败', e);
    // 表列表加载失败仅提示并清空展示，数据源本身不受影响
    notifyError('获取表列表失败');
    tablesData.value = [];
  } finally {
    tablesLoading.value = false;
  }
};

// 单表直达新建数据集
const handleCreateDatasetFromTable = row => {
  router.push({ path: '/warehouse/dataset', query: { datasourceId: currentDsId.value, table: row.tableName } });
};

// 点击表查看字段
const handleTableClick = async row => {
  selectedTable.value = row.tableName;
  fieldsLoading.value = true;
  try {
    const res = await getDatasourceTableFields(currentDsId.value, row.tableName);
    fieldsData.value = res.data || [];
  } catch (e) {
    console.warn('[datasource] 数据源字段列表加载失败', e);
    // 字段列表加载失败仅提示并清空展示，数据源本身不受影响
    notifyError('获取字段列表失败');
    fieldsData.value = [];
  } finally {
    fieldsLoading.value = false;
  }
};

// ── Excel 导入 ──────────────────────────────────
const excelDialogVisible = ref(false);
const excelImporting = ref(false);
const excelUploadRef = ref(null);
const groupTree = ref([]);
const excelForm = reactive({
  name: '',
  groupId: null,
  file: null
});

function handleExcelFileChange(uploadFile) {
  excelForm.file = uploadFile.raw;
}

function resetExcelForm() {
  excelForm.name = '';
  excelForm.groupId = null;
  excelForm.file = null;
}

async function loadGroupTree() {
  try {
    const res = await getDatasetGroupTree();
    groupTree.value = res.data || [];
  } catch (e) {
    console.error(e);
  }
}

// PRG-08 下载进行中按钮自带转圈（GET blob 不触发全局遮罩，此处补触发点局部反馈）
const templateDownloading = ref(false);

async function handleDownloadTemplate() {
  if (templateDownloading.value) return;
  templateDownloading.value = true;
  try {
    const blob = await downloadImportTemplate();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = '数据导入模板.xlsx';
    a.click();
    URL.revokeObjectURL(url);
  } catch (e) {
    console.error(e);
    notifyError('模板下载失败');
  } finally {
    templateDownloading.value = false;
  }
}

const openExcelDialog = () => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  excelDialogVisible.value = true;
};

async function handleExcelImport() {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  if (!excelForm.name) {
    notifyWarning('请输入数据集名称');
    return;
  }
  if (!excelForm.file) {
    notifyWarning('请选择 Excel 文件');
    return;
  }
  excelImporting.value = true;
  try {
    const res = await importExcel(excelForm.file, excelForm.name, excelForm.groupId);
    const data = res.data || {};
    notifySuccess(`导入成功：${data.rowCount || 0} 行数据，${data.fieldCount || 0} 个字段`);
    excelDialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error(e);
    notifyError('Excel 导入失败');
  } finally {
    excelImporting.value = false;
  }
}

// 初始化
onMounted(() => {
  fetchData();
  loadGroupTree();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
.ds-name {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-width: 0;
  overflow: hidden;
  font-weight: 500;
  /* 超长名称（Excel 导入/越限数据）必须在单元格内截断；省略号 + 悬浮 tooltip 看全文 */
}
.ds-name span {
  /* flex 子项默认按内容宽度撑开，必须显式允许收缩，否则长串会把整列撑爆 */
  flex: 1;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.drawer-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 数据源类型 → 图标颜色（B11-4：语义类替代模板内字面色值） */
.ds-type--primary {
  color: var(--ai-color-info);
}

.ds-type--danger {
  color: var(--ai-color-danger);
}

.ds-type--warning {
  color: var(--ai-color-warning-strong);
}

.ds-type--success {
  color: var(--ai-color-success);
}

.ds-type--neutral {
  color: var(--ai-text-secondary);
}

.excel-upload-icon {
  font-size: var(--ai-icon-size-xl);
  color: var(--ai-text-placeholder);
}
</style>
