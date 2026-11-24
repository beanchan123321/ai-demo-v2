<!-- @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 数据源页对齐 DatasourceController 真实契约（ADV-124） -->
<template>
  <div class="page-shell dw-page">
    <FilterBar
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-form-item label="数据源类型">
        <el-select
          v-model="query.type"
          placeholder="全部类型"
          clearable
          style="width: 140px"
        >
          <el-option
            v-for="item in typeOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="关键词">
        <el-input
          v-model="query.keyword"
          placeholder="搜索名称或描述"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
    </FilterBar>

    <section class="panel-card table-card">
      <div class="table-toolbar">
        <el-button
          type="primary"
          @click="openCreate"
        >
          <el-icon>
            <Plus />
          </el-icon>
          <span>新增数据源</span>
        </el-button>
        <el-button @click="openImport">
          <el-icon>
            <Upload />
          </el-icon>
          <span>Excel 导入</span>
        </el-button>
      </div>
      <div class="panel-card__body table-body">
        <div
          v-if="loading && !list.length"
          class="skeleton-list"
          aria-label="加载中"
        >
          <div
            v-for="index in 5"
            :key="index"
            class="skeleton-row shimmer"
          />
        </div>
        <el-table
          v-else
          v-loading="loading"
          :data="list"
          row-key="id"
          class="data-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            prop="name"
            label="名称"
            min-width="200"
          >
            <template #default="{ row }">
              <div class="name-cell">
                <el-icon class="name-icon">
                  <Connection />
                </el-icon>
                <span class="strong">{{ row.name || '-' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="type"
            label="类型"
            width="110"
          >
            <template #default="{ row }">
              <el-tag
                effect="plain"
                size="small"
              >
                {{ typeLabel(row.type) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="描述"
            min-width="320"
          >
            <template #default="{ row }">
              <span
                class="cell-ellipsis"
                :title="row.description"
              >{{ row.description || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="100"
          >
            <template #default="{ row }">
              <StatusTag
                :value="statusKey(row.status)"
                :map="statusMap"
              />
            </template>
          </el-table-column>
          <el-table-column
            prop="createTime"
            label="创建时间"
            width="170"
            sortable
          >
            <template #default="{ row }">
              <span class="muted">{{ formatDateTime(row.createTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="330"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="primary"
                  :loading="testingId === row.id"
                  :disabled="testingId !== '' && testingId !== row.id"
                  @click="handleTest(row)"
                >
                  测试
                </el-button>
                <el-button
                  link
                  type="primary"
                  @click="openTables(row)"
                >
                  数据表
                </el-button>
                <el-button
                  link
                  type="primary"
                  @click="openDetail(row)"
                >
                  详情
                </el-button>
                <el-dropdown
                  trigger="click"
                  @command="(command) => handleCommand(command, row)"
                >
                  <el-button
                    link
                    type="primary"
                    class="more-trigger"
                  >
                    更多
                    <el-icon class="el-icon--right">
                      <MoreFilled />
                    </el-icon>
                  </el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item
                        command="copy"
                        :disabled="copyingId !== ''"
                      >
                        复制数据源
                      </el-dropdown-item>
                      <el-dropdown-item
                        command="delete"
                        divided
                        :disabled="deletingId !== ''"
                      >
                        删除数据源
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              :title="loadError ? '数据源加载失败' : '暂无数据源'"
              :description="loadError ? '请检查网络或稍后重试，已保留当前筛选条件。' : '点击“新增数据源”接入第一个业务连接。'"
            >
              <el-button
                v-if="loadError"
                type="primary"
                plain
                @click="handleSearch"
              >
                重新加载
              </el-button>
              <el-button
                v-else
                link
                type="primary"
                @click="handleReset"
              >
                重置筛选
              </el-button>
            </EmptyState>
          </template>
        </el-table>
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      class="dw-datasource-dialog"
      :title="editingId ? '编辑数据源' : '新增数据源'"
      width="800px"
      top="4vh"
      :close-on-click-modal="false"
      :before-close="handleBeforeClose"
      @closed="handleDialogClosed"
    >
      <div
        v-if="editLoading"
        v-loading="true"
        class="dialog-loading"
        element-loading-text="加载数据源配置..."
      />
      <el-form
        v-else
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item
          label="数据源名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="100"
            show-word-limit
            placeholder="请输入数据源名称"
          />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="可选，描述该数据源用途（不超过1000字）"
          />
        </el-form-item>
        <el-form-item
          label="数据源类型"
          prop="type"
        >
          <el-radio-group
            v-model="form.type"
            @change="handleTypeChange"
          >
            <el-radio-button
              v-for="item in creatableTypeOptions"
              :key="item.value"
              :value="item.value"
            >
              {{ item.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>

        <template v-if="form.type === 'api'">
          <div class="form-divider">
            <span>API 配置（apiDefinitions）</span>
          </div>
          <el-form-item
            label="配置 JSON"
            prop="apiConfigText"
          >
            <el-input
              v-model="form.apiConfigText"
              type="textarea"
              :rows="12"
              class="mono"
              placeholder="粘贴包含 apiDefinitions 数组的 JSON 配置"
            />
            <div class="form-help">
              支持多个 apiDefinitions 定义；编辑时密码、Token 等敏感字段以 ****** 回显，原样保存即保留原值。
              <el-button
                link
                type="primary"
                @click="fillApiExample"
              >
                填入示例
              </el-button>
              <el-button
                link
                type="primary"
                @click="formatApiConfig"
              >
                格式化 JSON
              </el-button>
            </div>
          </el-form-item>
        </template>

        <template v-else>
          <div class="form-divider">
            <span>{{ typeLabel(form.type) }} 连接配置</span>
          </div>
          <el-form-item label="连接方式">
            <el-radio-group v-model="form.connectionType">
              <el-radio-button value="host">
                主机名
              </el-radio-button>
              <el-radio-button value="jdbc">
                JDBC 连接
              </el-radio-button>
            </el-radio-group>
          </el-form-item>
          <div
            v-if="form.connectionType === 'host'"
            class="conn-row"
          >
            <el-form-item
              class="conn-row__main"
              label="主机地址"
              prop="host"
            >
              <el-input
                v-model="form.host"
                placeholder="如 192.168.1.100 或 db.example.com"
              />
            </el-form-item>
            <el-form-item
              class="conn-row__port"
              label="端口"
              prop="port"
            >
              <el-input-number
                v-model="form.port"
                :min="1"
                :max="65535"
                :precision="0"
                controls-position="right"
                style="width: 180px"
              />
            </el-form-item>
          </div>
          <el-form-item
            v-else
            label="JDBC URL"
            prop="jdbcUrl"
          >
            <el-input
              v-model="form.jdbcUrl"
              placeholder="jdbc:mysql://host:3306/db?useSSL=false"
            />
          </el-form-item>
          <el-form-item
            label="数据库名"
            prop="database"
          >
            <el-input
              v-model="form.database"
              placeholder="要连接的数据库名称"
            />
          </el-form-item>
          <div class="conn-row">
            <el-form-item
              class="conn-row__main"
              label="用户名"
              prop="username"
            >
              <el-input
                v-model="form.username"
                placeholder="数据库用户名"
                autocomplete="off"
              />
            </el-form-item>
            <el-form-item
              class="conn-row__main"
              label="密码"
              prop="password"
            >
              <el-input
                v-model="form.password"
                type="password"
                show-password
                autocomplete="new-password"
                :placeholder="editingId ? '不修改请保持 ******' : '请输入连接密码'"
              />
            </el-form-item>
          </div>
          <el-collapse class="advanced-collapse">
            <el-collapse-item
              title="高级配置"
              name="advanced"
            >
              <el-form-item label="字符集">
                <el-select
                  v-model="form.charset"
                  style="width: 220px"
                >
                  <el-option
                    label="utf8mb4"
                    value="utf8mb4"
                  />
                  <el-option
                    label="utf8"
                    value="utf8"
                  />
                  <el-option
                    label="gbk"
                    value="gbk"
                  />
                </el-select>
              </el-form-item>
            </el-collapse-item>
          </el-collapse>
        </template>
      </el-form>
      <template #footer>
        <div class="dialog-footer dialog-footer--split">
          <el-button
            :loading="testingDraft"
            :disabled="editLoading || testingDraft"
            @click="handleTestFromDialog"
          >
            测试连接
          </el-button>
          <div class="dialog-footer__main">
            <el-button @click="closeDialog">
              取消
            </el-button>
            <el-button
              type="primary"
              :loading="submitting"
              :disabled="submitting || editLoading"
              @click="submitForm"
            >
              {{ editingId ? '保存' : '创建' }}
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <el-drawer
      v-model="detailVisible"
      title="数据源详情"
      :size="drawerSize"
      destroy-on-close
    >
      <div
        v-if="detailLoading"
        v-loading="true"
        class="drawer-loading"
        element-loading-text="加载中..."
      />
      <template v-else-if="detail">
        <el-descriptions
          :column="1"
          border
        >
          <el-descriptions-item label="名称">
            {{ detail.name || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="类型">
            {{ typeLabel(detail.type) }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <StatusTag
              :value="statusKey(detail.status)"
              :map="statusMap"
            />
          </el-descriptions-item>
          <el-descriptions-item label="创建时间">
            {{ formatDateTime(detail.createTime) }}
          </el-descriptions-item>
          <el-descriptions-item label="描述">
            {{ detail.description || '-' }}
          </el-descriptions-item>
        </el-descriptions>

        <div
          v-if="isApiType(detail.type)"
          class="drawer-section"
        >
          <div class="drawer-section__title">
            API 操作
          </div>
          <div class="drawer-actions">
            <el-button
              :loading="apiTesting"
              :disabled="apiTesting"
              @click="handleApiTestAll"
            >
              批量测试接口
            </el-button>
            <el-button
              :loading="apiStructureLoading"
              :disabled="apiStructureLoading"
              @click="handleApiStructure"
            >
              查看数据结构
            </el-button>
            <el-button
              type="primary"
              plain
              :loading="apiRefreshing"
              :disabled="apiRefreshing"
              @click="handleApiRefresh"
            >
              立即刷新
            </el-button>
          </div>
          <el-table
            v-if="apiTestResults.length"
            :data="apiTestResults"
            size="small"
            class="drawer-table"
          >
            <el-table-column
              prop="name"
              label="接口"
              min-width="140"
            />
            <el-table-column
              prop="url"
              label="地址"
              min-width="200"
            >
              <template #default="{ row }">
                <span
                  class="cell-ellipsis mono"
                  :title="row.url"
                >{{ row.url || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="结果"
              width="90"
            >
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="String(row.status).toUpperCase() === 'SUCCESS' ? 'success' : 'danger'"
                >
                  {{ String(row.status).toUpperCase() === 'SUCCESS' ? '成功' : '失败' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              label="耗时"
              width="80"
            >
              <template #default="{ row }">
                {{ row.durationMs != null ? row.durationMs + 'ms' : '-' }}
              </template>
            </el-table-column>
            <el-table-column
              prop="errorMessage"
              label="错误信息"
              min-width="160"
            >
              <template #default="{ row }">
                {{ row.errorMessage || '-' }}
              </template>
            </el-table-column>
          </el-table>
          <pre
            v-if="apiStructureText"
            class="json-view"
          >{{ apiStructureText }}</pre>
        </div>

        <div class="drawer-section">
          <div class="drawer-section__title">
            引用数据集（{{ detail.datasets?.length || 0 }}）
          </div>
          <el-table
            :data="detail.datasets || []"
            size="small"
            class="drawer-table"
            empty-text="暂无数据集引用该数据源"
          >
            <el-table-column
              prop="name"
              label="数据集"
              min-width="180"
            />
            <el-table-column
              prop="type"
              label="类型"
              width="90"
            />
            <el-table-column
              label="Doris 同步"
              width="110"
            >
              <template #default="{ row }">
                {{ Number(row.dorisSync) === 1 ? '已同步' : '未同步' }}
              </template>
            </el-table-column>
          </el-table>
        </div>
      </template>
      <EmptyState
        v-else
        title="详情加载失败"
        description="请关闭后重试。"
      />
    </el-drawer>

    <el-drawer
      v-model="tablesVisible"
      title="数据表浏览"
      :size="drawerSize"
      destroy-on-close
    >
      <div
        v-if="tablesLoading"
        v-loading="true"
        class="drawer-loading"
        element-loading-text="加载数据表..."
      />
      <template v-else-if="tablesError">
        <EmptyState
          title="数据表加载失败"
          description="请检查连接配置或稍后重试。"
        >
          <el-button
            type="primary"
            plain
            @click="loadTables"
          >
            重新加载
          </el-button>
        </EmptyState>
      </template>
      <div
        v-else
        class="table-browser"
      >
        <div class="table-browser__list">
          <el-table
            :data="tables"
            size="small"
            highlight-current-row
            empty-text="该数据源下暂无数据表"
            @current-change="handleTableSelect"
          >
            <el-table-column
              label="表名"
              min-width="160"
            >
              <template #default="{ row }">
                <span class="mono">{{ tableNameOf(row) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="comment"
              label="注释"
              min-width="120"
            />
          </el-table>
        </div>
        <div class="table-browser__fields">
          <div class="drawer-section__title">
            字段{{ currentTable ? ' · ' + currentTable : '' }}
          </div>
          <el-table
            v-loading="fieldsLoading"
            :data="fields"
            size="small"
            max-height="520"
            empty-text="请选择左侧数据表查看字段"
          >
            <el-table-column
              prop="name"
              label="字段"
              min-width="140"
            >
              <template #default="{ row }">
                <span class="mono">{{ row.name }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="type"
              label="类型"
              min-width="120"
            />
            <el-table-column
              prop="comment"
              label="注释"
              min-width="140"
            />
            <el-table-column
              label="主键"
              width="70"
            >
              <template #default="{ row }">
                {{ row.primaryKey ? '是' : '-' }}
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>
    </el-drawer>

    <el-dialog
      v-model="importVisible"
      title="Excel 导入数据源"
      width="620px"
      :close-on-click-modal="false"
      @closed="resetImport"
    >
      <el-form
        ref="importFormRef"
        :model="importForm"
        :rules="importRules"
        label-position="top"
      >
        <el-form-item
          label="数据源名称"
          prop="name"
        >
          <el-input
            v-model="importForm.name"
            maxlength="100"
            show-word-limit
            placeholder="导入后生成的数据源名称"
          />
        </el-form-item>
        <el-form-item label="归属数据集分组（可选）">
          <el-select
            v-model="importForm.groupId"
            clearable
            :loading="groupLoading"
            placeholder="不选择则归入未分组"
            style="width: 100%"
          >
            <el-option
              v-for="item in groupOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="导入文件"
          prop="file"
        >
          <el-upload
            ref="uploadRef"
            v-model:file-list="importFileList"
            :auto-upload="false"
            :limit="1"
            accept=".xlsx,.xls,.csv"
            :on-change="handleFileChange"
            :on-remove="handleFileRemove"
            :on-exceed="handleFileExceed"
          >
            <el-button>
              <el-icon>
                <Upload />
              </el-icon>
              <span>选择文件</span>
            </el-button>
            <template #tip>
              <div class="el-upload__tip">
                支持 .xlsx / .xls / .csv，单文件不超过 20MB。
              </div>
            </template>
          </el-upload>
          <div class="form-help">
            <el-button
              link
              type="primary"
              :loading="templateDownloading"
              :disabled="templateDownloading"
              @click="handleDownloadTemplate"
            >
              下载导入模板
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="importVisible = false">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="importSubmitting"
            :disabled="importSubmitting"
            @click="submitImport"
          >
            开始导入
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, genFileId } from 'element-plus'
import { Connection, MoreFilled, Plus, Upload } from '@element-plus/icons-vue'
import { EmptyState, FilterBar, StatusTag, formatDateTime, useTablePage } from '@web/shared/src'
import {
  apiStructure,
  apiTestAll,
  copyDatasource,
  createDatasource,
  deleteDatasource,
  downloadImportTemplate,
  getDatasetGroupTree,
  getDatasourceBase,
  getDatasourceDetail,
  getDatasourcePage,
  getDatasourceTableFields,
  getDatasourceTables,
  getDatasourceTypes,
  importExcel,
  refreshApiDatasource,
  updateDatasource,
  validateDatasource,
  validateDatasourceById
} from '../api/warehouse'

const TYPE_LABELS = {
  mysql: 'MySQL',
  postgresql: 'PostgreSQL',
  opengauss: 'openGauss',
  doris: 'Doris',
  api: 'API',
  excel: 'Excel 文件'
}
const DEFAULT_PORTS = { mysql: 3306, postgresql: 5432, opengauss: 5432, doris: 9030 }
const API_EXAMPLE = JSON.stringify({
  apiDefinitions: [
    {
      name: '示例接口',
      url: 'https://api.example.com/users',
      method: 'GET',
      dataPath: '$.data'
    }
  ]
}, null, 2)

const statusMap = {
  success: { label: '正常', tone: 'success' },
  error: { label: '异常', tone: 'danger' },
  unknown: { label: '未测试', tone: 'neutral' }
}

const typeList = ref(Object.keys(TYPE_LABELS))
const typeOptions = computed(() => typeList.value.map((value) => ({ value, label: TYPE_LABELS[value] || value })))
const creatableTypeOptions = computed(() => typeOptions.value.filter((item) => item.value !== 'excel'))

function typeLabel(value) {
  const key = String(value ?? '').toLowerCase()
  return TYPE_LABELS[key] || String(value ?? '-')
}

function isApiType(value) {
  return String(value ?? '').toLowerCase() === 'api'
}

function statusKey(value) {
  if (value === 1 || value === '1' || value === true) return 'success'
  if (value === 0 || value === '0' || value === false) return 'error'
  const key = String(value ?? '').toLowerCase()
  return statusMap[key] ? key : 'unknown'
}

async function loadTypes() {
  try {
    const res = await getDatasourceTypes()
    const data = res?.data ?? res
    const list = (Array.isArray(data) ? data : [])
      .map((item) => (typeof item === 'string' ? item : item?.value ?? item?.type))
      .filter(Boolean)
      .map((item) => String(item).toLowerCase())
    if (list.length) typeList.value = Array.from(new Set(list))
  } catch {
    /* 类型清单加载失败时保留内置口径，筛选仍可用 */
  }
}

const loadError = ref(false)

async function loader(params) {
  try {
    const res = await getDatasourcePage(params)
    loadError.value = false
    return res
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', type: '' })

function handleSearch() {
  load(true)
}

function handleReset() {
  reset()
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

function saveBlob(blob, fileName) {
  if (!(blob instanceof Blob)) {
    ElMessage.error('导出内容异常，请稍后重试')
    return
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

/* ── 新增 / 编辑 ─────────────────────────────────────────── */
const dialogVisible = ref(false)
const submitting = ref(false)
const editLoading = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')
const testingId = ref('')
const testingDraft = ref(false)
const deletingId = ref('')
const copyingId = ref('')

function defaultForm() {
  return {
    name: '',
    description: '',
    type: 'mysql',
    connectionType: 'host',
    host: '',
    port: 3306,
    jdbcUrl: '',
    database: '',
    username: '',
    password: '',
    charset: 'utf8mb4',
    apiConfigText: ''
  }
}

const form = reactive(defaultForm())

function validatePort(rule, value, callback) {
  if (form.type === 'api') {
    callback()
    return
  }
  const port = Number(value)
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    callback(new Error('端口需为 1-65535 的整数'))
    return
  }
  callback()
}

function validateHost(rule, value, callback) {
  if (form.type === 'api' || form.connectionType !== 'host') {
    callback()
    return
  }
  const host = String(value || '').trim()
  if (!/^(?=.{1,253}$)[a-zA-Z0-9](?:[a-zA-Z0-9.-]*[a-zA-Z0-9])?$/.test(host)) {
    callback(new Error('请输入 IP 或域名，不能包含协议与路径'))
    return
  }
  callback()
}

function validateJdbcUrl(rule, value, callback) {
  if (form.type === 'api' || form.connectionType !== 'jdbc') {
    callback()
    return
  }
  if (!/^jdbc:[A-Za-z][\w-]*:\/\//.test(String(value || '').trim())) {
    callback(new Error('请输入合法 JDBC URL，如 jdbc:mysql://host:3306/db'))
    return
  }
  callback()
}

function validateDatabase(rule, value, callback) {
  if (form.type === 'api') {
    callback()
    return
  }
  if (!/^[a-zA-Z0-9_$.*-]{1,64}$/.test(String(value || '').trim())) {
    callback(new Error('库名仅支持字母、数字、_ $ . * -'))
    return
  }
  callback()
}

function validateUsername(rule, value, callback) {
  if (form.type === 'api') {
    callback()
    return
  }
  if (!/^[a-zA-Z0-9_$.-]{1,64}$/.test(String(value || '').trim())) {
    callback(new Error('账号仅支持字母、数字、_ $ . -'))
    return
  }
  callback()
}

function validatePassword(rule, value, callback) {
  if (form.type === 'api') {
    callback()
    return
  }
  if (!editingId.value && !value) {
    callback(new Error('请输入连接密码'))
    return
  }
  callback()
}

function validateApiConfig(rule, value, callback) {
  if (form.type !== 'api') {
    callback()
    return
  }
  const text = String(value || '').trim()
  if (!text) {
    callback(new Error('请输入 API 配置 JSON'))
    return
  }
  try {
    const parsed = JSON.parse(text)
    if (!parsed || !Array.isArray(parsed.apiDefinitions) || parsed.apiDefinitions.length === 0) {
      callback(new Error('配置需包含至少一个 apiDefinitions 定义'))
      return
    }
  } catch {
    callback(new Error('JSON 格式不正确，请检查括号与逗号'))
    return
  }
  callback()
}

const rules = {
  name: [{ required: true, message: '请输入数据源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择数据源类型', trigger: 'change' }],
  host: [{ validator: validateHost, trigger: 'blur' }],
  jdbcUrl: [{ validator: validateJdbcUrl, trigger: 'blur' }],
  port: [{ validator: validatePort, trigger: 'change' }],
  database: [{ validator: validateDatabase, trigger: 'blur' }],
  username: [{ validator: validateUsername, trigger: 'blur' }],
  password: [{ validator: validatePassword, trigger: 'blur' }],
  apiConfigText: [{ validator: validateApiConfig, trigger: 'blur' }]
}

function parseConfiguration(raw) {
  if (!raw) return {}
  if (typeof raw === 'object') return raw
  try {
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

function prettyJson(raw) {
  const parsed = parseConfiguration(raw)
  if (!Object.keys(parsed).length) return String(raw ?? '')
  return JSON.stringify(parsed, null, 2)
}

function isDirty() {
  return JSON.stringify(form) !== snapshot.value
}

function confirmDiscard() {
  return ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

function handleBeforeClose(done) {
  if (editLoading.value || !isDirty()) {
    done()
    return
  }
  confirmDiscard().then(() => done()).catch(() => {})
}

async function closeDialog() {
  if (isDirty()) {
    try {
      await confirmDiscard()
    } catch {
      return
    }
  }
  dialogVisible.value = false
}

function handleDialogClosed() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function fillFormFromRecord(record) {
  const config = parseConfiguration(record.configuration)
  const type = String(record.type || 'mysql').toLowerCase()
  Object.assign(form, {
    ...defaultForm(),
    name: record.name ?? '',
    description: record.description ?? '',
    type: TYPE_LABELS[type] ? type : 'mysql'
  })
  if (form.type === 'api') {
    form.apiConfigText = record.configuration ? prettyJson(record.configuration) : ''
    return
  }
  form.connectionType = config.connectionType === 'jdbc' ? 'jdbc' : 'host'
  form.host = config.host ?? ''
  form.port = Number(config.port) || DEFAULT_PORTS[form.type] || 3306
  form.jdbcUrl = config.jdbcUrl ?? ''
  form.database = config.database ?? ''
  form.username = config.username ?? ''
  form.password = config.password ?? '******'
  form.charset = config.charset || 'utf8mb4'
}

async function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, defaultForm())
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  editLoading.value = true
  try {
    const res = await getDatasourceBase(row.id)
    const data = res?.data ?? res
    const record = Array.isArray(data) ? data.find((item) => String(item.id) === String(row.id)) : data
    if (!record) throw new Error('数据源配置不存在')
    fillFormFromRecord(record)
    snapshot.value = JSON.stringify(form)
    await nextTick()
    formRef.value?.clearValidate()
  } catch {
    dialogVisible.value = false
  } finally {
    editLoading.value = false
  }
}

function handleTypeChange(type) {
  if (editingId.value) return
  if (form.connectionType === 'host') {
    form.port = DEFAULT_PORTS[type] || 3306
  }
}

function fillApiExample() {
  form.apiConfigText = API_EXAMPLE
}

function formatApiConfig() {
  const text = String(form.apiConfigText || '').trim()
  if (!text) return
  try {
    form.apiConfigText = JSON.stringify(JSON.parse(text), null, 2)
    ElMessage.success('已格式化')
  } catch {
    ElMessage.error('JSON 格式不正确，无法格式化')
  }
}

function buildConfiguration() {
  if (form.type === 'api') {
    return form.apiConfigText.trim()
  }
  const config = { connectionType: form.connectionType }
  if (form.connectionType === 'jdbc') {
    config.jdbcUrl = form.jdbcUrl.trim()
  } else {
    config.host = form.host.trim()
    config.port = Number(form.port)
  }
  config.database = form.database.trim()
  config.username = form.username.trim()
  const password = form.password || (editingId.value ? '******' : '')
  if (password) config.password = password
  if (form.charset) config.charset = form.charset
  return JSON.stringify(config)
}

async function submitForm() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      description: form.description.trim(),
      type: form.type,
      configuration: buildConfiguration()
    }
    const res = editingId.value
      ? await updateDatasource(editingId.value, payload)
      : await createDatasource(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '数据源已更新' : '数据源已创建'))
    await load()
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

function describeCheck(result) {
  if (!result) return '连接成功'
  if (result.success === false) return ''
  const version = result.version ? '（' + result.version + '）' : ''
  return (result.message || '连接成功') + version
}

async function handleTest(row) {
  if (testingId.value) return
  testingId.value = row.id
  try {
    const res = await validateDatasourceById(row.id)
    const result = res?.data ?? res
    if (result?.success === false) ElMessage.error(result.message || '连接测试失败')
    else ElMessage.success(describeCheck(result))
  } catch {
    /* 请求层已提示 */
  } finally {
    testingId.value = ''
    await load()
  }
}

async function handleTestFromDialog() {
  if (testingDraft.value || editLoading.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  testingDraft.value = true
  try {
    const res = await validateDatasource({
      name: form.name.trim(),
      description: form.description.trim(),
      type: form.type,
      configuration: buildConfiguration()
    })
    const result = res?.data ?? res
    if (result?.success === false) ElMessage.error(result.message || '连接测试失败')
    else ElMessage.success(describeCheck(result))
  } catch {
    /* 请求层已提示 */
  } finally {
    testingDraft.value = false
  }
}

async function handleCommand(command, row) {
  if (command === 'copy') await handleCopy(row)
  if (command === 'delete') await handleDelete(row)
}

async function handleCopy(row) {
  if (copyingId.value) return
  copyingId.value = row.id
  try {
    const res = await copyDatasource(row.id)
    ElMessage.success(res?.message || '数据源已复制')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    copyingId.value = ''
  }
}

async function handleDelete(row) {
  if (deletingId.value) return
  try {
    await ElMessageBox.confirm(
      '删除后「' + (row.name || '该数据源') + '」的关联数据集与同步任务可能失效，且不可恢复。',
      '删除数据源？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await deleteDatasource(row.id)
    ElMessage.success(res?.message || '数据源已删除')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingId.value = ''
  }
}

/* ── 详情 / API 操作 ─────────────────────────────────────── */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const apiTesting = ref(false)
const apiStructureLoading = ref(false)
const apiRefreshing = ref(false)
const apiTestResults = ref([])
const apiStructureText = ref('')

async function openDetail(row) {
  detail.value = null
  apiTestResults.value = []
  apiStructureText.value = ''
  detailVisible.value = true
  detailLoading.value = true
  try {
    const res = await getDatasourceDetail(row.id)
    detail.value = res?.data ?? res
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function handleApiTestAll() {
  if (!detail.value || apiTesting.value) return
  apiTesting.value = true
  try {
    const res = await apiTestAll(detail.value.id)
    const data = res?.data ?? res
    apiTestResults.value = Array.isArray(data) ? data : []
    const failed = apiTestResults.value.filter((item) => String(item.status).toUpperCase() !== 'SUCCESS').length
    if (failed) ElMessage.warning(failed + ' 个接口测试失败，请查看明细')
    else ElMessage.success('全部接口测试通过')
  } catch {
    /* 请求层已提示 */
  } finally {
    apiTesting.value = false
  }
}

async function handleApiStructure() {
  if (!detail.value || apiStructureLoading.value) return
  apiStructureLoading.value = true
  try {
    const res = await apiStructure(detail.value.id, 0)
    const raw = res?.data ?? res
    apiStructureText.value = typeof raw === 'string' ? prettyJson(raw) : JSON.stringify(raw, null, 2)
  } catch {
    /* 请求层已提示 */
  } finally {
    apiStructureLoading.value = false
  }
}

async function handleApiRefresh() {
  if (!detail.value || apiRefreshing.value) return
  try {
    await ElMessageBox.confirm('将逐表全量拉取接口数据并物化到 Doris，可能耗时较长。是否继续？', '立即刷新 API 数据源？', {
      type: 'warning',
      confirmButtonText: '立即刷新',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  apiRefreshing.value = true
  try {
    const res = await refreshApiDatasource(detail.value.id)
    const data = res?.data ?? res
    ElMessage.success('刷新完成' + (data?.tableCount != null ? '，共 ' + data.tableCount + ' 张表' : ''))
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    apiRefreshing.value = false
  }
}

/* ── 数据表浏览 ─────────────────────────────────────────── */
const tablesVisible = ref(false)
const tablesLoading = ref(false)
const tablesError = ref(false)
const tables = ref([])
const fields = ref([])
const fieldsLoading = ref(false)
const currentTable = ref('')
let tablesOwnerId = ''

function tableNameOf(row) {
  return row?.tableName ?? row?.name ?? '-'
}

async function loadTables() {
  if (!tablesOwnerId) return
  tablesLoading.value = true
  tablesError.value = false
  try {
    const res = await getDatasourceTables(tablesOwnerId)
    const data = res?.data ?? res
    tables.value = Array.isArray(data) ? data : []
  } catch {
    tablesError.value = true
    tables.value = []
  } finally {
    tablesLoading.value = false
  }
}

async function openTables(row) {
  tablesOwnerId = row.id
  tables.value = []
  fields.value = []
  currentTable.value = ''
  tablesVisible.value = true
  await loadTables()
}

async function handleTableSelect(row) {
  if (!row) return
  const tableName = tableNameOf(row)
  if (!tableName || tableName === '-') return
  currentTable.value = tableName
  fields.value = []
  fieldsLoading.value = true
  try {
    const res = await getDatasourceTableFields(tablesOwnerId, tableName)
    const data = res?.data ?? res
    fields.value = Array.isArray(data) ? data : []
  } catch {
    fields.value = []
  } finally {
    fieldsLoading.value = false
  }
}

/* ── Excel 导入 ─────────────────────────────────────────── */
const importVisible = ref(false)
const importSubmitting = ref(false)
const templateDownloading = ref(false)
const importFormRef = ref(null)
const uploadRef = ref(null)
const importFileList = ref([])
const importForm = reactive({ name: '', groupId: '', file: null })
const groupOptions = ref([])
const groupLoading = ref(false)

const importRules = {
  name: [{ required: true, message: '请输入数据源名称', trigger: 'blur' }],
  file: [{
    validator: (rule, value, callback) => {
      if (!importForm.file) {
        callback(new Error('请选择要导入的文件'))
        return
      }
      callback()
    },
    trigger: 'change'
  }]
}

function flattenGroups(nodes, out = [], depth = 0) {
  for (const node of nodes || []) {
    out.push({ id: node.id, label: '　'.repeat(depth) + (node.name || '-') })
    if (Array.isArray(node.children) && node.children.length) flattenGroups(node.children, out, depth + 1)
  }
  return out
}

async function loadGroups() {
  groupLoading.value = true
  try {
    const res = await getDatasetGroupTree()
    const data = res?.data ?? res
    groupOptions.value = flattenGroups(Array.isArray(data) ? data : [])
  } catch {
    groupOptions.value = []
  } finally {
    groupLoading.value = false
  }
}

function openImport() {
  Object.assign(importForm, { name: '', groupId: '', file: null })
  importFileList.value = []
  importVisible.value = true
  loadGroups()
  nextTick(() => importFormRef.value?.clearValidate())
}

function handleFileChange(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw) {
    importForm.file = null
    return
  }
  if (raw.size > 20 * 1024 * 1024) {
    ElMessage.error('文件超过 20MB 上限')
    importFileList.value = []
    importForm.file = null
    return
  }
  importForm.file = raw
  importFormRef.value?.validateField('file').catch(() => {})
}

function handleFileRemove() {
  importForm.file = null
}

function handleFileExceed(files) {
  const file = files[0]
  if (!file) return
  uploadRef.value?.clearFiles()
  file.uid = genFileId()
  uploadRef.value?.handleStart(file)
}

function resetImport() {
  Object.assign(importForm, { name: '', groupId: '', file: null })
  importFileList.value = []
  importFormRef.value?.clearValidate()
}

async function handleDownloadTemplate() {
  if (templateDownloading.value) return
  templateDownloading.value = true
  try {
    const blob = await downloadImportTemplate()
    saveBlob(blob, '数据导入模板.xlsx')
  } catch {
    /* 请求层已提示 */
  } finally {
    templateDownloading.value = false
  }
}

async function submitImport() {
  if (importSubmitting.value) return
  try {
    await importFormRef.value?.validate()
  } catch {
    return
  }
  importSubmitting.value = true
  try {
    const res = await importExcel(importForm.file, importForm.name.trim(), importForm.groupId || '')
    const data = res?.data ?? res
    importVisible.value = false
    const detailText = data?.tableName
      ? '已生成数据表 ' + data.tableName + '，写入 ' + (data.rowCount ?? 0) + ' 行、' + (data.fieldCount ?? 0) + ' 个字段。'
      : '导入成功：' + (data?.success ?? 0) + ' 条成功，' + (data?.fail ?? 0) + ' 条失败。'
    await ElMessageBox.alert(detailText, '导入完成', { confirmButtonText: '知道了' })
    await load()
  } catch {
    /* 请求层已提示，保留弹窗内容 */
  } finally {
    importSubmitting.value = false
  }
}

/* ── 视口 ───────────────────────────────────────────────── */
const isNarrow = ref(false)
const drawerSize = computed(() => (isNarrow.value ? '92%' : '680px'))

function syncViewport() {
  isNarrow.value = window.innerWidth <= 900
}

onMounted(() => {
  syncViewport()
  window.addEventListener('resize', syncViewport)
  loadTypes()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncViewport)
})
</script>

<style scoped>
.dw-page {
  gap: 16px;
}

/* Figma 63:2：卡片圆角 12；筛选卡边框 #cbd5e1、高 66（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 16px 0;
  flex-wrap: wrap;
}

.table-body {
  padding: 12px 16px 16px;
}

/* Figma 63:2 表头：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
.data-table :deep(th.el-table__cell) {
  font-weight: 500;
  color: #1f2937;
}

.data-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

.data-table :deep(.el-tag) {
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  background: var(--success-soft);
  color: var(--success-strong);
}

.data-table :deep(.status-tag) {
  /* Figma 60:328 紧凑变体：h20 / px7，其余样式由共享 StatusTag 提供 */
  height: 20px;
  padding: 0 7px;
}


.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
}

.dw-page :deep(.filter-bar__search),
.dw-page :deep(.filter-bar__reset) {
  min-width: 74px;
  height: 32px;
  padding: 0 15px;
  gap: 0;
}

.dw-page :deep(.filter-bar__search > span),
.dw-page :deep(.filter-bar__reset > span) {
  margin-left: 0;
}

.dw-page :deep(.filter-bar__search .el-icon + span),
.dw-page :deep(.filter-bar__reset .el-icon + span) {
  margin-left: 0;
}

/* el-icon :size="16" 为内联字号，Figma 60:175 图标为 14px，需内联级覆盖 */
.dw-page :deep(.filter-bar__search .el-icon),
.dw-page :deep(.filter-bar__reset .el-icon) {
  font-size: 14px !important;
}

.strong {
  font-weight: 600;
  color: var(--ink-900);
}

.mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Menlo, Consolas, monospace);
}

.cell-ellipsis {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.name-icon {
  color: var(--brand-500);
  flex: none;
}

.row-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
}

.row-actions :deep(.el-button + .el-button) {
  margin-left: 6px;
}

.more-trigger {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 0;
}

.skeleton-row {
  height: 38px;
  border-radius: 8px;
}

.form-divider {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 4px 0 18px;
  color: var(--ink-700);
  font-size: 13px;
  font-weight: 600;
}

.form-divider::before,
.form-divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--border-default);
}

.conn-row {
  display: flex;
  gap: 16px;
  width: 100%;
}

.conn-row__main {
  flex: 1;
  min-width: 0;
}

.conn-row__port {
  flex: none;
}

.advanced-collapse {
  margin-bottom: 4px;
  border-top: 1px solid var(--border-default);
  border-bottom: 1px solid var(--border-default);
}

.advanced-collapse :deep(.el-collapse-item__header) {
  font-size: 13px;
  color: var(--ink-700);
}

.advanced-collapse :deep(.el-collapse-item__content) {
  padding-bottom: 16px;
}

.form-help {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.8;
  color: var(--ink-500);
}

.dialog-footer {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dialog-footer--split {
  justify-content: space-between;
}

.dialog-footer__main {
  display: flex;
  gap: 8px;
}

.dialog-loading,
.drawer-loading {
  min-height: 220px;
}

.drawer-section {
  margin-top: 20px;
}

.drawer-section__title {
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.drawer-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.drawer-table {
  margin-top: 8px;
}

.json-view {
  max-height: 320px;
  margin: 12px 0 0;
  padding: 12px;
  overflow: auto;
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Menlo, Consolas, monospace);
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  background: #f8fafc;
  border: 1px solid var(--border-default);
  border-radius: 8px;
}

.table-browser {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.table-browser__list {
  flex: 0 0 46%;
  min-width: 0;
}

.table-browser__fields {
  flex: 1;
  min-width: 0;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-datasource-dialog) {
  max-height: 90vh;
}

:global(.dw-datasource-dialog .el-dialog__body) {
  max-height: calc(90vh - 152px);
  overflow-y: auto;
}

:global(.dw-datasource-dialog .el-dialog__footer) {
  border-top: 1px solid var(--border-default);
  padding: 14px 24px;
}

@media (width <= 900px) {
  .table-body {
    padding: 12px 12px 16px;
  }

  .table-toolbar {
    padding: 16px 12px 0;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }

  .conn-row {
    flex-direction: column;
    gap: 0;
  }

  .table-browser {
    flex-direction: column;
  }

  .table-browser__list {
    flex: none;
    width: 100%;
  }

  .table-browser__fields {
    width: 100%;
  }
}
</style>

