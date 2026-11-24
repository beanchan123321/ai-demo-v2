<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S2486 忽略异常补注释；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：引用关系行按钮 loading 改按行 id，仅被点击行转圈-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩（复制/测试/删除行级转圈+同组互斥禁点、模板下载按钮转圈）-->
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增/复制/编辑/删除与 Excel 导入补 ensurePermission
守卫（无权限不允许打开弹窗；导入入口函数化） //@AI-GEN:2026-10-23 [FIX] by [GLM] CHB - 修复复制数据源 API
调用和复制模式表单预填 //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB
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
        <el-form-item>
          <el-button type="primary" @click="handleSearch">
            <el-icon><Search /></el-icon>搜索
          </el-button>
          <el-button @click="handleReset">
            <el-icon><RefreshLeft /></el-icon>重置
          </el-button>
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
      <el-table :data="tableData" v-loading="loading" class="tm-table" table-layout="fixed">
        <template #empty><el-empty description="暂无数据源" :image-size="80" /></template>
        <el-table-column prop="name" label="名称" width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="ds-name">
              <el-icon
                :style="{
                  color:
                    row.type === 'mysql'
                      ? '#409eff'
                      : row.type === 'postgresql' || row.type === 'opengauss'
                        ? '#f56c6c'
                        : row.type === 'doris'
                          ? '#e6a23c'
                          : row.type === 'excel'
                            ? '#67c23a'
                            : 'var(--ai-text-secondary)'
                }"
              >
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
            <el-tag
              :type="
                row.type === 'mysql'
                  ? ''
                  : row.type === 'postgresql' || row.type === 'opengauss'
                    ? 'danger'
                    : row.type === 'doris'
                      ? 'warning'
                      : row.type === 'excel'
                        ? 'success'
                        : 'info'
              "
              size="small"
            >
              {{
                row.type === 'mysql'
                  ? 'MySQL'
                  : row.type === 'postgresql'
                    ? 'PostgreSQL'
                    : row.type === 'opengauss'
                      ? 'OpenGauss'
                      : row.type === 'doris'
                        ? 'Doris'
                        : row.type === 'excel'
                          ? 'Excel'
                          : 'API'
              }}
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
        <el-table-column label="操作" width="450" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            <el-button link @click="handleEdit(row)" v-if="hasPermission('warehouse:datasource:manage')"
              >编辑</el-button>
            <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（数据源复制）-->
            <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（详情改为引用关系）-->
            <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（引用关系触发按钮 loading）-->
            <el-button link :loading="detailLoadingId === row.id" @click="handleDetail(row)">引用关系</el-button>
            <!--PRG-08 复制/测试/删除进行中按钮自带行级转圈，同组写操作按钮互斥禁点 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
            <el-button
              link
              :loading="copyingId === row.id"
              :disabled="testingId === row.id || deletingId === row.id"
              @click="handleCopy(row)"
              v-if="hasPermission('warehouse:datasource:manage')"
              >复制</el-button>
            <el-button
              link
              :loading="testingId === row.id"
              :disabled="copyingId === row.id || deletingId === row.id"
              @click="handleValidate(row)"
              v-if="hasPermission('warehouse:datasource:manage')"
              >测试</el-button>
            <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#40）API 数据源也可浏览表：后端把 apiDefinitions 按数字下标映射为 TableInfo -->
            <el-button
              link
              @click="handleShowTables(row)"
              v-if="
                row.type === 'mysql' ||
                row.type === 'postgresql' ||
                row.type === 'opengauss' ||
                row.type === 'doris' ||
                row.type === 'api'
              "
              >数据表</el-button>
            <el-button
              link
              type="danger"
              :loading="deletingId === row.id"
              :disabled="copyingId === row.id || testingId === row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('warehouse:datasource:manage')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（数据源引用关系：被数据集引用清单）-->
      <el-dialog v-model="detailVisible" :title="`引用关系 - ${detailData.name || ''}`" width="640px">
        <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（新增更新按钮：弹窗内重新拉取引用数据）-->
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
      <div class="pagination-wrapper tm-pagination">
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
        <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#41）表列表限高，内部滚动防抽屉撑爆 -->
        <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#40）API 数据源：tableName 是数字下标、comment 是 API 名称，优先显示名称 -->
        <el-table :data="tablesData" border stripe size="small" max-height="45vh" @row-click="handleTableClick">
          <el-table-column prop="tableName" label="表名" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">{{
              currentDsType === 'api' ? row.comment || row.tableName : row.tableName
            }}</template>
          </el-table-column>
          <el-table-column prop="comment" label="注释" min-width="120" show-overflow-tooltip />
          <el-table-column label="操作" width="110" align="center">
            <template #default="{ row }">
              <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（单表直达新建数据集）-->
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
        <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#41）字段列表限高，内部滚动防抽屉撑爆 -->
        <el-table :data="fieldsData" v-loading="fieldsLoading" border stripe size="small" max-height="30vh">
          <el-table-column prop="name" label="字段名" min-width="120" show-overflow-tooltip />
          <el-table-column prop="type" label="类型" width="120" />
          <el-table-column prop="comment" label="注释" min-width="140" show-overflow-tooltip />
        </el-table>
      </template>
    </el-drawer>

    <!-- Excel 导入弹窗 -->
    <el-dialog
      v-model="excelDialogVisible"
      title="Excel 文件导入"
      width="500px"
      destroy-on-close
      @closed="resetExcelForm"
    >
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 14px"
        title="Excel 首行为字段名（导入后成为数据集字段），第二行起为数据，列类型自动识别"
        description="不确定格式请先下载导入模板参照填写"
      />
      <el-form @submit.prevent :model="excelForm" label-width="100px" label-position="top">
        <el-form-item>
          <!--PRG-08 下载进行中按钮自带转圈 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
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
            <el-icon style="font-size: 40px; color: #c0c4cc"><Upload /></el-icon>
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
    </el-dialog>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router';
import { ref, reactive, onMounted } from 'vue';
import { Search, Refresh, RefreshLeft, Plus, Coin, Link, Grid, Upload, Download } from '@element-plus/icons-vue';
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#43）复制改走服务端 copyDatasource；getDatasourceById 仅剩 handleCopy 在用，随之移除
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
} from '@/api/warehouse';
import { ElMessage, ElMessageBox } from 'element-plus';
import { hasPermission, ensurePermission } from '@/utils/permission';
import { formatDateTime } from '@/utils/formatDate';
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
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#40）记录当前抽屉所属数据源类型，API 数据源表名列显示 API 名称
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

// 重置
const handleReset = () => {
  searchForm.type = undefined;
  searchForm.keyword = '';
  pageParams.pageNum = 1;
  fetchData();
};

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
//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（数据源复制：打开新增窗口并预填所选数据源内容，由用户编辑后保存）
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#43）改回服务端复制：原"拉脱敏详情预填表单再保存"的复制路径，详情接口返回的脱敏掩码（******）会被当作真实凭据提交，复制的库类数据源测试连接 403/认证失败；服务端在库内复制凭据不经过前端，安全且不失真。复制成功后如需改名请走编辑。
// PRG-08 复制进行中按行 id 记录：触发按钮自带行级转圈，同组写操作按钮互斥禁点 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
const copyingId = ref(null);
const testingId = ref(null);
const deletingId = ref(null);

const handleCopy = async row => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  if (copyingId.value) return;
  copyingId.value = row.id;
  try {
    await copyDatasource(row.id);
    ElMessage.success('复制成功，如需改名请在列表中编辑副本');
    fetchData();
  } catch (e) {
    console.error(e);
    ElMessage.error('复制失败');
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

// 数据源详情（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）
const detailVisible = ref(false);
const detailData = ref({});
const refDatasets = ref([]);
const detailLoading = ref(false);
/** 正在加载引用关系的行 id：行按钮只让被点击的那一行转圈（原布尔会让所有行同时转，OCR medium） */
const detailLoadingId = ref(null);
const detailRow = ref(null);
// 弹窗内「更新」按钮复用（AI-GEN:2026-10-21 [MOD] by [GLM] ZR）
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
  //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR（文案对齐产品文档 5.3：未引用时二次确认）
  ElMessageBox.confirm(`确定删除该数据源吗？删除后不可恢复`, `删除数据源「${row.name}」`, {
    confirmButtonText: '确定删除',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      deletingId.value = row.id;
      try {
        await deleteDatasource(row.id);
        ElMessage.success('删除成功');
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
      ElMessage.success(`连接成功${result.version ? '（' + result.version + '）' : ''}`);
    } else {
      ElMessage.error(result?.message || '连接失败');
    }
  } catch (e) {
    console.warn('[datasource] 数据源连接测试失败', e);
    // 连接测试失败仅提示（拦截器已输出错误详情），行级 testing 状态由 finally 复位
    ElMessage.error('连接测试失败');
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
    ElMessage.error('获取表列表失败');
    tablesData.value = [];
  } finally {
    tablesLoading.value = false;
  }
};

// 单表直达新建数据集（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）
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
    ElMessage.error('获取字段列表失败');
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

//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR Excel 导入模板下载
// PRG-08 下载进行中按钮自带转圈（GET blob 不触发全局遮罩，此处补触发点局部反馈） //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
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
    ElMessage.error('模板下载失败');
  } finally {
    templateDownloading.value = false;
  }
}

//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 导入弹窗入口函数化挂权限守卫（原模板内联开弹窗无法拦截）
const openExcelDialog = () => {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  excelDialogVisible.value = true;
};

async function handleExcelImport() {
  if (!ensurePermission('warehouse:datasource:manage')) return;
  if (!excelForm.name) {
    ElMessage.warning('请输入数据集名称');
    return;
  }
  if (!excelForm.file) {
    ElMessage.warning('请选择 Excel 文件');
    return;
  }
  excelImporting.value = true;
  try {
    const res = await importExcel(excelForm.file, excelForm.name, excelForm.groupId);
    const data = res.data || {};
    ElMessage.success(`导入成功：${data.rowCount || 0} 行数据，${data.fieldCount || 0} 个字段`);
    excelDialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error(e);
    ElMessage.error('Excel 导入失败');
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
</style>
