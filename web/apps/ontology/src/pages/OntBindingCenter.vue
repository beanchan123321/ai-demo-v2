<template>
  <div class="ont-page">
    <header class="ont-header ont-card">
      <div>
        <h2 class="ont-title">绑定治理与体检中心</h2>
        <p class="ont-subtitle">全量三绑定健康度巡检、漂移告警处置、数仓反向导入与行列权限配置</p>
      </div>
      <div class="ont-actions">
        <el-button class="ai-btn-secondary" @click="openReverseDialog">
          从数仓表反向导入草稿
        </el-button>
        <el-button class="ai-btn-glow" :loading="checking" @click="handleDriftCheck">
          一键体检
        </el-button>
      </div>
    </header>

    <!-- 漂移告警横幅 -->
    <el-alert
      v-if="driftedCount > 0"
      type="warning"
      show-icon
      :closable="false"
      :title="`检测到 ${driftedCount} 项绑定存在 DRIFTED 漂移，请核对物理表字段、知识资产或 Agent 工具状态`"
    />

    <!-- 健康度 KPI 卡 -->
    <section class="ont-kpi-grid">
      <div class="ont-kpi-card ont-card">
        <span class="kpi-label">总绑定资产</span>
        <strong class="kpi-value">{{ totalBindings }}</strong>
      </div>
      <div class="ont-kpi-card ont-card">
        <span class="kpi-label">健康 (SYNCED)</span>
        <strong class="kpi-value is-success">{{ syncedCount }}</strong>
      </div>
      <div class="ont-kpi-card ont-card">
        <span class="kpi-label">漂移 (DRIFTED)</span>
        <strong class="kpi-value is-danger">{{ driftedCount }}</strong>
      </div>
      <div class="ont-kpi-card ont-card">
        <span class="kpi-label">最近体检未知 (UNKNOWN)</span>
        <strong class="kpi-value is-warn">{{ lastDegradedCount }}</strong>
      </div>
    </section>

    <section class="ont-card">
      <el-skeleton v-if="loading" :rows="6" animated />
      <el-tabs v-else v-model="activeTab">
        <el-tab-pane label="数据绑定与行列权限" name="data">
          <el-table :data="dataBindings" size="small">
            <el-table-column prop="sourceService" label="来源服务" width="130" />
            <el-table-column prop="datasetOrTable" label="物理表/数据集" min-width="150" />
            <el-table-column prop="rowScopeField" label="行级权限字段" width="130" />
            <el-table-column prop="maskRuleCodesJson" label="列级脱敏规则" min-width="140" />
            <el-table-column label="漂移状态" width="110">
              <template #default="{ row }">
                <span class="ont-pill" :class="`is-${(row.driftStatus || 'SYNCED').toLowerCase()}`">
                  {{ row.driftStatus || 'SYNCED' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="配置" width="120">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openMappingEditor(row)">映射与脱敏</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="知识绑定" name="kb">
          <el-table :data="kbBindings" size="small">
            <el-table-column prop="classId" label="本体类ID" width="150" />
            <el-table-column prop="targetType" label="目标类型" width="130" />
            <el-table-column prop="targetId" label="目标资产ID" min-width="150" />
            <el-table-column prop="bindingWeight" label="权重" width="90" />
            <el-table-column prop="driftStatus" label="漂移状态" width="110" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="动作绑定" name="action">
          <el-table :data="actions" size="small">
            <el-table-column prop="actionCode" label="动作编码" min-width="130" />
            <el-table-column prop="actionName" label="动作名称" min-width="130" />
            <el-table-column prop="targetType" label="目标类型" width="90" />
            <el-table-column prop="targetCode" label="Tool/Skill 编码" min-width="140" />
            <el-table-column prop="requiredPermCode" label="权限码" width="130" />
            <el-table-column prop="driftStatus" label="漂移状态" width="110" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </section>

    <!-- 反向导入草稿向导弹窗 -->
    <el-dialog v-model="reverseVisible" title="从数仓表反向导入本体草稿" width="600px">
      <el-form ref="reverseFormRef" :model="reverseForm" :rules="reverseRules" label-width="108px">
        <el-form-item label="来源服务" prop="sourceService">
          <el-select v-model="reverseForm.sourceService" style="width: 100%">
            <el-option label="data-warehouse" value="data-warehouse" />
            <el-option label="monitor-service" value="monitor-service" />
          </el-select>
        </el-form-item>
        <el-form-item label="物理表名" prop="datasetOrTable">
          <el-input v-model="reverseForm.datasetOrTable" placeholder="如 dwd_sales_order" />
        </el-form-item>
        <el-form-item label="目标类编码">
          <el-input v-model="reverseForm.classCode" placeholder="留空则按表名自动生成" />
        </el-form-item>
        <el-form-item label="目标类名称">
          <el-input v-model="reverseForm.className" placeholder="如 销售订单" />
        </el-form-item>
        <el-form-item label="行级隔离字段">
          <el-input v-model="reverseForm.rowScopeField" placeholder="如 dept_id 或 owner_id" />
        </el-form-item>
        <el-form-item label="字段清单(可选)">
          <div class="col-editor">
            <div v-for="(col, idx) in reverseForm.columns" :key="idx" class="col-row">
              <el-input v-model="col.columnName" placeholder="列名" size="small" />
              <el-input v-model="col.dataType" placeholder="类型(VARCHAR/INT)" size="small" />
              <el-input v-model="col.comment" placeholder="中文注释" size="small" />
            </div>
            <el-button class="ai-btn-ghost" size="small" @click="addReverseColumn">+ 添加字段</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="reverseVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" :loading="submitting" @click="submitReverseDraft">生成草稿</el-button>
      </template>
    </el-dialog>

    <!-- 可视化字段映射与行/列权限弹窗 -->
    <el-dialog v-model="mappingVisible" title="可视化字段映射与行列权限配置" width="520px">
      <el-form :model="mappingForm" label-width="112px">
        <el-form-item label="行级权限字段">
          <el-input v-model="mappingForm.rowScopeField" placeholder="如 dept_id / owner_id" />
        </el-form-item>
        <el-form-item label="列级脱敏规则">
          <el-select v-model="mappingForm.maskRules" multiple style="width: 100%">
            <el-option label="手机号 (PHONE)" value="PHONE" />
            <el-option label="身份证 (ID_CARD)" value="ID_CARD" />
            <el-option label="邮箱 (EMAIL)" value="EMAIL" />
            <el-option label="密钥 (SECRET)" value="SECRET" />
          </el-select>
        </el-form-item>
        <el-form-item label="字段映射 JSON">
          <el-input v-model="mappingForm.fieldMappingJson" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="mappingVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" :loading="submitting" @click="saveMapping">保存配置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { notifyError, notifySuccess, notifyWarning } from '@web/shared/utils/notify';
import {
  listDataBindings,
  listKnowledgeBindings,
  listOntActions,
  reverseDraftFromTable,
  runDriftCheck,
  saveDataBinding
} from '@web/shared/src/api/ontology';

const loading = ref(false);
const checking = ref(false);
const submitting = ref(false);
const activeTab = ref('data');

const dataBindings = ref([]);
const kbBindings = ref([]);
const actions = ref([]);
const lastDegradedCount = ref(0);

const reverseVisible = ref(false);
const reverseFormRef = ref(null);
const reverseForm = reactive({
  sourceService: 'data-warehouse',
  datasetOrTable: '',
  classCode: '',
  className: '',
  rowScopeField: 'dept_id',
  columns: [{ columnName: 'id', dataType: 'BIGINT', comment: '主键', primaryKey: true }]
});
const reverseRules = {
  sourceService: [{ required: true, message: '请选择来源服务', trigger: 'change' }],
  datasetOrTable: [{ required: true, message: '请输入物理表名', trigger: 'blur' }]
};

const mappingVisible = ref(false);
const mappingForm = reactive({
  id: null,
  classId: null,
  sourceService: '',
  datasetOrTable: '',
  primaryKeyField: '',
  displayField: '',
  rowScopeField: '',
  maskRules: [],
  fieldMappingJson: '{}'
});

const allBindings = computed(() => [...dataBindings.value, ...kbBindings.value, ...actions.value]);
const totalBindings = computed(() => allBindings.value.length);
const driftedCount = computed(() => allBindings.value.filter((i) => i.driftStatus === 'DRIFTED').length);
const syncedCount = computed(() => allBindings.value.filter((i) => (i.driftStatus || 'SYNCED') === 'SYNCED').length);

async function loadBindings() {
  loading.value = true;
  try {
    const [d, k, a] = await Promise.all([listDataBindings(null), listKnowledgeBindings(null), listOntActions(null)]);
    dataBindings.value = d.data || [];
    kbBindings.value = k.data || [];
    actions.value = a.data || [];
  } catch (err) {
    notifyError(err?.message || '加载绑定数据失败');
  } finally {
    loading.value = false;
  }
}

async function handleDriftCheck() {
  checking.value = true;
  try {
    const res = await runDriftCheck(null);
    const report = res.data;
    lastDegradedCount.value = report?.degradedCount || 0;
    if ((report?.driftedCount || 0) > 0) {
      notifyWarning(`体检完成：发现 ${report.driftedCount} 项漂移`);
    } else {
      notifySuccess(`体检完成：共核验 ${report?.totalChecked || 0} 项，全部健康`);
    }
    await loadBindings();
  } catch (err) {
    notifyError(err?.message || '漂移体检失败');
  } finally {
    checking.value = false;
  }
}

function openReverseDialog() {
  reverseVisible.value = true;
}

function addReverseColumn() {
  reverseForm.columns.push({ columnName: '', dataType: 'VARCHAR', comment: '', nullable: true, primaryKey: false });
}

async function submitReverseDraft() {
  const valid = await reverseFormRef.value?.validate().catch(() => false);
  if (!valid) return;
  submitting.value = true;
  try {
    const res = await reverseDraftFromTable({
      ...reverseForm,
      columns: reverseForm.columns.filter((c) => c.columnName?.trim())
    });
    notifySuccess(`已生成草稿类 ${res.data?.classCode}（含 ${res.data?.propertyCount || 0} 个属性）`);
    reverseVisible.value = false;
    await loadBindings();
  } finally {
    submitting.value = false;
  }
}

function openMappingEditor(row) {
  let parsedRules;
  try {
    parsedRules = JSON.parse(row.maskRuleCodesJson || '[]');
  } catch {
    parsedRules = [];
  }
  Object.assign(mappingForm, {
    id: row.id,
    classId: row.classId,
    sourceService: row.sourceService,
    datasetOrTable: row.datasetOrTable,
    primaryKeyField: row.primaryKeyField,
    displayField: row.displayField,
    rowScopeField: row.rowScopeField || '',
    maskRules: parsedRules,
    fieldMappingJson: row.fieldMappingJson || '{}'
  });
  mappingVisible.value = true;
}

async function saveMapping() {
  submitting.value = true;
  try {
    await saveDataBinding({
      id: mappingForm.id,
      classId: mappingForm.classId,
      sourceService: mappingForm.sourceService,
      datasetOrTable: mappingForm.datasetOrTable,
      primaryKeyField: mappingForm.primaryKeyField,
      displayField: mappingForm.displayField,
      rowScopeField: mappingForm.rowScopeField,
      maskRuleCodesJson: JSON.stringify(mappingForm.maskRules || []),
      fieldMappingJson: mappingForm.fieldMappingJson
    });
    notifySuccess('映射与脱敏规则已保存');
    mappingVisible.value = false;
    await loadBindings();
  } finally {
    submitting.value = false;
  }
}

onMounted(loadBindings);
</script>

<style scoped>
.ont-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.ont-card {
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-card);
  border-radius: 14px;
  padding: 16px;
  box-shadow: var(--ai-shadow-card);
}

.ont-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.ont-title {
  margin: 0;
  font-size: 18px;
  color: var(--ai-text-primary);
}

.ont-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.ont-actions {
  display: flex;
  gap: 8px;
}

.ont-kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.ont-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.kpi-label {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.kpi-value {
  font-size: 24px;
  color: var(--ai-text-primary);
}

.kpi-value.is-success {
  color: var(--ai-color-success);
}

.kpi-value.is-danger {
  color: var(--ai-color-danger);
}

.kpi-value.is-warn {
  color: var(--ai-color-warning-strong);
}

.ont-pill {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 11px;
  background: var(--ai-bg-soft);
  color: var(--ai-text-secondary);
}

.ont-pill.is-drifted {
  background: var(--ai-glow-danger);
  color: var(--ai-color-danger);
}

.ont-pill.is-synced {
  background: var(--ai-color-primary-bg);
  color: var(--ai-color-primary);
}

.col-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.col-row {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 8px;
}
</style>
