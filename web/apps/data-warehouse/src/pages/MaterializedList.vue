<template>
  <div class="materialized-container tm-page">
    <el-card shadow="never" class="tm-card">
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('warehouse:materialized:config')">
          <el-icon><Plus /></el-icon>新增物化表
        </el-button>
        <el-button
          :loading="refreshLoading"
          @click="handleRefreshAll"
          v-if="hasPermission('warehouse:materialized:manage')"
        >
          <el-icon><Refresh /></el-icon>刷新全部
        </el-button>
      </div>

      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="tableData"
        :loading="loading"
        empty-text="暂无物化表配置"
        title-prop="tableName"
        :status-prop="row => ({ label: row.enabled === 1 ? '已启用' : '已停用', type: row.enabled === 1 ? 'success' : 'info' })"
        :fields="[
          { label: '刷新顺序', prop: 'sortOrder' },
          { label: '间隔(秒)', prop: 'refreshInterval' },
          { label: '说明', prop: 'description' }
        ]"
        :row-actions="row => [
          { key: 'refresh', label: '刷新', visible: hasPermission('warehouse:materialized:manage'), loading: !!row._refreshing, disabled: deletingId === row.id, handler: () => handleRefreshOne(row) },
          { key: 'edit', label: '编辑', tone: 'primary', visible: hasPermission('warehouse:materialized:config'), disabled: deletingId === row.id, handler: () => handleEdit(row) },
          { key: 'delete', label: '删除', danger: true, visible: hasPermission('warehouse:materialized:config'), loading: deletingId === row.id, handler: () => handleDelete(row) }
        ]"
        :show-pagination="false"
      />
      <el-table v-else :data="tableData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <template #empty><el-empty description="暂无物化表配置" :image-size="80" /></template>
        <el-table-column type="index" label="序号" width="70" align="center" />
        <el-table-column prop="sortOrder" label="刷新顺序" width="90" align="center" />
        <el-table-column prop="tableName" label="表名" min-width="180" show-overflow-tooltip />
        <el-table-column prop="description" label="说明" min-width="150" show-overflow-tooltip />
        <el-table-column prop="enabled" label="启用" width="80" align="center">
          <template #default="{ row }">
            
            <el-switch
              v-if="hasPermission('warehouse:materialized:config')"
              v-model="row.enabled"
              :active-value="1"
              :inactive-value="0"
              :loading="!!togglingMap[row.id]"
              :disabled="!!togglingMap[row.id]"
              @change="handleToggle(row)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="refreshInterval" label="间隔(秒)" width="90" align="right" />
        <el-table-column prop="refreshSql" label="刷新 SQL" min-width="300" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tooltip :content="row.refreshSql" placement="top" :show-after="300">
              <code class="sql-preview">{{ row.refreshSql?.substring(0, 80) }}...</code>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="185" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button
              link
              @click="handleRefreshOne(row)"
              :loading="row._refreshing"
              :disabled="deletingId === row.id"
              v-if="hasPermission('warehouse:materialized:manage')"
              >刷新</el-button>
            <el-button
              link
              type="primary"
              @click="handleEdit(row)"
              :disabled="deletingId === row.id"
              v-if="hasPermission('warehouse:materialized:config')"
              >编辑</el-button>
            <el-button
              link
              type="danger"
              :loading="deletingId === row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('warehouse:materialized:config')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增/编辑弹窗 -->
    <el-drawer v-model="dialogVisible" :title="isEdit ? '编辑物化表' : '新增物化表'" size="min(92vw, 700px)" destroy-on-close class="ai-drawer">
      <el-form @submit.prevent ref="formRef" :model="form" :rules="rules" label-width="100px" label-position="top">
        <el-form-item label="表名" prop="tableName">
          <el-input
            v-model="form.tableName"
            placeholder="Doris 中的物化表名（字母/数字/下划线，非数字开头）"
            maxlength="100"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="说明" prop="description">
          <el-input v-model="form.description" placeholder="物化表用途说明" maxlength="500" show-word-limit />
        </el-form-item>
        <el-form-item label="刷新顺序">
          <el-input-number v-model="form.sortOrder" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="刷新间隔(秒)" prop="refreshInterval">
          <el-input-number v-model="form.refreshInterval" :min="60" :max="86400" :step="60" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="刷新 SQL" prop="refreshSql">
          <el-input
            v-model="form.refreshSql"
            type="textarea"
            :rows="8"
            placeholder="INSERT INTO table_name SELECT ... (TRUNCATE 后执行)"
          />
          <div class="form-hint">
            <span :class="{ 'text-danger': sqlByteLen > 65535 }">{{ sqlByteLen }} / 65535 字节</span>
            （中文字符按 3 字节计，超出数据库 TEXT 上限将无法保存）
          </div>
          <div class="form-hint">
            保存时会自动创建或同步 Doris 表结构：SQL 新增列会自动添加，移除的非 Key 列会自动删除；刷新时重算数据。请确保
            SQL 至少返回一个字段，且输出列名唯一。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">{{
          isEdit ? '保存' : '创建'
        }}</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue';
import { Plus, Refresh } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import { notifySuccess } from '@web/shared/utils/notify';
import {
  getMaterializedConfigList,
  addMaterializedConfig,
  updateMaterializedConfig,
  deleteMaterializedConfig,
  refreshAllMaterialized,
  refreshOneMaterialized
} from '@web/shared/src/api/warehouse';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();

const loading = ref(false);
const tableData = ref([]);
const refreshLoading = ref(false);

async function fetchData() {
  loading.value = true;
  try {
    const res = await getMaterializedConfigList();
    tableData.value = (res.data || []).map(r => ({ ...r, _refreshing: false }));
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
}

// ── 刷新 ──────────────────────────────────
async function handleRefreshAll() {
  if (!ensurePermission('warehouse:materialized:manage')) return;
  refreshLoading.value = true;
  try {
    const res = await refreshAllMaterialized();
    const results = res.data || {};
    const summary = Object.entries(results)
      .map(([k, v]) => `${k}: ${v}`)
      .join('\n');
    notifySuccess('物化表刷新完成');
    ElMessageBox.alert(summary, '刷新结果', { confirmButtonText: '确定' });
  } catch (e) {
    console.error(e);
  } finally {
    refreshLoading.value = false;
  }
}

async function handleRefreshOne(row) {
  if (!ensurePermission('warehouse:materialized:manage')) return;
  row._refreshing = true;
  try {
    const res = await refreshOneMaterialized(row.tableName);
    notifySuccess(res.data || '刷新完成');
  } catch (e) {
    console.error(e);
  } finally {
    row._refreshing = false;
  }
}

// ── 新增/编辑 ──────────────────────────────
const dialogVisible = ref(false);
const isEdit = ref(false);
const editingId = ref(null);
const submitLoading = ref(false);
const formRef = ref(null);

const form = reactive({
  tableName: '',
  description: '',
  refreshSql: '',
  sortOrder: 0,
  enabled: 1,
  refreshInterval: 300
});

// 表名口径与后端 MaterializedTableRefreshService.SAFE_IDENTIFIER 一致（中文名后端也会拒绝）；\w 即 [A-Za-z0-9_]
const SAFE_TABLE_NAME = /^[a-zA-Z_]\w*$/;

// utf8mb4 字节长度，与 MySQL 存储口径一致（中文 3 字节、emoji 4 字节）；TEXT 列上限按字节算
function utf8ByteLength(str) {
  return new TextEncoder().encode(str || '').length;
}

const sqlByteLen = computed(() => utf8ByteLength(form.refreshSql));

const rules = {
  tableName: [
    { required: true, whitespace: true, message: '请输入表名（不能只填空格）', trigger: 'blur' },
    { max: 100, message: '表名不能超过 100 个字符（数据库 VARCHAR(100)）', trigger: 'blur' },
    {
      pattern: SAFE_TABLE_NAME,
      message: '仅支持字母、数字和下划线，且不能以数字开头（中文与特殊字符不可用）',
      trigger: 'blur'
    }
  ],
  description: [
    { max: 500, message: '说明不能超过 500 个字符（数据库 VARCHAR(500），中文按 1 个字符计）', trigger: 'blur' }
  ],
  // 且刷新调度依赖该值——按必填拦截而非支持清空
  refreshInterval: [{ required: true, message: '请输入刷新间隔（秒）', trigger: 'blur' }],
  refreshSql: [
    { required: true, whitespace: true, message: '请输入刷新 SQL（不能只填空格）', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        const bytes = utf8ByteLength(value);
        if (bytes > 65535) {
          callback(
            new Error(`刷新 SQL 共 ${bytes} 字节，超出数据库 TEXT 上限 65535 字节（中文按 3 字节计），请精简后重试`)
          );
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ]
};

function handleAdd() {
  if (!ensurePermission('warehouse:materialized:config')) return;
  isEdit.value = false;
  editingId.value = null;
  Object.assign(form, {
    tableName: '',
    description: '',
    refreshSql: '',
    sortOrder: 99,
    enabled: 1,
    refreshInterval: 300
  });
  dialogVisible.value = true;
}

function handleEdit(row) {
  if (!ensurePermission('warehouse:materialized:config')) return;
  isEdit.value = true;
  editingId.value = row.id;
  Object.assign(form, {
    tableName: row.tableName,
    description: row.description || '',
    refreshSql: row.refreshSql,
    sortOrder: row.sortOrder ?? 0,
    enabled: row.enabled,
    refreshInterval: row.refreshInterval ?? 300
  });
  dialogVisible.value = true;
}

async function handleSubmit() {
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;
  submitLoading.value = true;
  try {
    if (isEdit.value) {
      await updateMaterializedConfig({ id: editingId.value, ...form });
      notifySuccess('修改成功');
    } else {
      await addMaterializedConfig(form);
      notifySuccess('创建成功');
    }
    dialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error(e);
  } finally {
    submitLoading.value = false;
  }
}

// PRG-08 启停进行中按行 id 记录：开关自带 loading+禁用防连点（不改变 v-model 先行语义，仅补反馈）
const togglingMap = reactive({});

async function handleToggle(row) {
  if (!ensurePermission('warehouse:materialized:config')) return;
  if (togglingMap[row.id]) return;
  togglingMap[row.id] = true;
  try {
    await updateMaterializedConfig({ id: row.id, enabled: row.enabled });
    notifySuccess(row.enabled ? '已启用' : '已禁用');
  } catch (e) {
    console.error(e);
  } finally {
    delete togglingMap[row.id];
  }
}

// PRG-08 删除进行中按行 id 记录：行删除按钮自带转圈，同组刷新/编辑按钮禁点（confirm 关闭后置位）
const deletingId = ref(null);

function handleDelete(row) {
  if (!ensurePermission('warehouse:materialized:config')) return;
  ElMessageBox.confirm(`确定删除物化表「${row.tableName}」？`, '提示', { type: 'warning' })
    .then(async () => {
      deletingId.value = row.id;
      try {
        await deleteMaterializedConfig(row.id);
        notifySuccess('删除成功');
        fetchData();
      } catch (e) {
        console.error(e);
      } finally {
        deletingId.value = null;
      }
    })
    .catch(() => {});
}

onMounted(() => {
  fetchData();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
.sql-preview {
  font-size: 12px;
  color: var(--ai-text-regular);
  background: var(--ai-bg-subtle);
  padding: 2px 6px;
  border-radius: 3px;
}

.form-hint {
  margin-top: var(--ai-space-1);
  font-size: var(--ai-font-size-xs);
  color: var(--ai-text-regular);
}

.text-danger {
  color: var(--ai-color-danger);
}
</style>
