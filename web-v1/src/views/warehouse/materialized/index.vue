<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6353 表名正则字符类改 \w 简写（首字符仍限字母/下划线，匹配集合不变）-->
<!--//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩（启用开关补 loading 防连点、删除按钮行级转圈+同组禁点；刷新全部/单表刷新/弹窗保存原有 loading 已覆盖）-->
<!--@AI-GEN:2026-11-16 [MOD] by [GLM] CHB 刷新间隔补必填校验（清空得 null 会被后端动态 UPDATE 跳过残留旧值，且调度依赖该值）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 物化表新增/编辑/启停/删除/刷新补 ensurePermission 守卫（无权限不允许打开弹窗/执行）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增/编辑表单补校验：表名必填去空白+ASCII格式+100字符、说明500字符、刷新SQL按utf8mb4字节(中文3B)≤65535，口径对齐后端SAFE_IDENTIFIER与dw_materialized_table列宽-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-16 [MOD] by [GLM] CHB-->
<!-- @AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/操作列绿红链接） -->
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

      <el-table :data="tableData" v-loading="loading" class="tm-table">
        <template #empty><el-empty description="暂无物化表配置" :image-size="80" /></template>
        <el-table-column type="index" label="序号" width="70" align="center" />
        <el-table-column prop="sortOrder" label="刷新顺序" width="90" align="center" />
        <el-table-column prop="tableName" label="表名" min-width="180" show-overflow-tooltip />
        <el-table-column prop="description" label="说明" min-width="150" show-overflow-tooltip />
        <el-table-column prop="enabled" label="启用" width="80" align="center">
          <template #default="{ row }">
            <!--PRG-08 启停进行中开关自带 loading+禁用，防连点 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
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
        <el-table-column label="操作" width="200" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            <!--PRG-08 删除进行中：删除按钮自带行级转圈，同组刷新/编辑按钮禁点 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
            <el-button
              link
              @click="handleRefreshOne(row)"
              :loading="row._refreshing"
              :disabled="deletingId === row.id"
              v-if="hasPermission('warehouse:materialized:manage')"
              >刷新</el-button>
            <el-button
              link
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
    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑物化表' : '新增物化表'" width="700px" destroy-on-close>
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
          <div style="color: #606266; font-size: 12px; margin-top: 4px">
            <span :style="sqlByteLen > 65535 ? 'color:#f56c66' : ''">{{ sqlByteLen }} / 65535 字节</span>
            （中文字符按 3 字节计，超出数据库 TEXT 上限将无法保存）
          </div>
          <div style="color: #606266; font-size: 12px; margin-top: 4px">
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
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue';
import { Plus, Refresh } from '@element-plus/icons-vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  getMaterializedConfigList,
  addMaterializedConfig,
  updateMaterializedConfig,
  deleteMaterializedConfig,
  refreshAllMaterialized,
  refreshOneMaterialized
} from '@/api/warehouse';
import { hasPermission, ensurePermission } from '@/utils/permission';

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
    ElMessage.success('物化表刷新完成');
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
    ElMessage.success(res.data || '刷新完成');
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
  // @AI-GEN 2026-11-16 [NEW] GLM CHB 刷新间隔必填：el-input-number 清空得 null，后端动态 UPDATE 跳过 null 会残留旧值，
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
      ElMessage.success('修改成功');
    } else {
      await addMaterializedConfig(form);
      ElMessage.success('创建成功');
    }
    dialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error(e);
  } finally {
    submitLoading.value = false;
  }
}

// PRG-08 启停进行中按行 id 记录：开关自带 loading+禁用防连点（不改变 v-model 先行语义，仅补反馈） //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
const togglingMap = reactive({});

async function handleToggle(row) {
  if (!ensurePermission('warehouse:materialized:config')) return;
  if (togglingMap[row.id]) return;
  togglingMap[row.id] = true;
  try {
    await updateMaterializedConfig({ id: row.id, enabled: row.enabled });
    ElMessage.success(row.enabled ? '已启用' : '已禁用');
  } catch (e) {
    console.error(e);
  } finally {
    delete togglingMap[row.id];
  }
}

// PRG-08 删除进行中按行 id 记录：行删除按钮自带转圈，同组刷新/编辑按钮禁点（confirm 关闭后置位） //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
const deletingId = ref(null);

function handleDelete(row) {
  if (!ensurePermission('warehouse:materialized:config')) return;
  ElMessageBox.confirm(`确定删除物化表「${row.tableName}」？`, '提示', { type: 'warning' })
    .then(async () => {
      deletingId.value = row.id;
      try {
        await deleteMaterializedConfig(row.id);
        ElMessage.success('删除成功');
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
  color: #606266;
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 3px;
}
</style>
