<template>
  <div class="kb-ontology-page tm-page">
    <el-card
      shadow="never"
      class="tm-card"
    >
      <el-tabs v-model="activeTab">
        <el-tab-pane
          label="本体概念类"
          name="classes"
        >
          <div class="toolbar">
            <el-button
              v-if="hasPermission('kb:ontology:edit')"
              type="primary"
              :icon="Plus"
              @click="openClassDialog(0)"
            >
              新建根概念类
            </el-button>
            <el-button
              :icon="RefreshLeft"
              @click="loadClasses"
            >
              刷新
            </el-button>
          </div>
          <el-table
            v-loading="loading"
            :data="classTree"
            row-key="id"
            default-expand-all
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
              width="150"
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
              width="340"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  link
                  type="primary"
                  @click="openProps(row)"
                >
                  属性
                </el-button>
                <el-button
                  link
                  type="primary"
                  @click="openHistory(row)"
                >
                  审批记录
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:edit')"
                  link
                  type="primary"
                  @click="openClassDialog(row.id)"
                >
                  加子类
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:edit') && isEditableStatus(row.approvalStatus)"
                  link
                  type="primary"
                  @click="submitClass(row)"
                >
                  提交
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="success"
                  @click="approveClass(row)"
                >
                  通过
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:approve') && row.approvalStatus === 'PENDING'"
                  link
                  type="warning"
                  @click="rejectClass(row)"
                >
                  驳回
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:edit') && isEditableStatus(row.approvalStatus)"
                  link
                  type="primary"
                  @click="openClassDialog(row.parentId, row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="hasPermission('kb:ontology:edit') && isEditableStatus(row.approvalStatus)"
                  link
                  type="danger"
                  @click="removeClass(row)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane
          label="本体关系"
          name="relations"
        >
          <div class="toolbar">
            <el-button
              v-if="hasPermission('kb:ontology:edit')"
              type="primary"
              :icon="Plus"
              @click="openRelDialog()"
            >
              新建关系
            </el-button>
            <el-button
              :icon="RefreshLeft"
              @click="loadRelations"
            >
              刷新
            </el-button>
          </div>
          <el-table
            v-loading="relLoading"
            :data="relations"
            class="tm-table"
          >
            <el-table-column
              label="源概念类"
              min-width="150"
            >
              <template #default="{ row }">
                {{ className(row.sourceClassId) }}
              </template>
            </el-table-column>
            <el-table-column
              prop="code"
              label="关系编码"
              width="150"
            />
            <el-table-column
              prop="name"
              label="关系名称"
              min-width="150"
            />
            <el-table-column
              label="目标概念类"
              min-width="150"
            >
              <template #default="{ row }">
                {{ className(row.targetClassId) }}
              </template>
            </el-table-column>
            <el-table-column
              v-if="hasPermission('kb:ontology:edit')"
              label="操作"
              width="140"
              fixed="right"
            >
              <template #default="{ row }">
                <el-button
                  link
                  type="primary"
                  @click="openRelDialog(row)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="danger"
                  @click="removeRel(row)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog
      v-model="classDialog.visible"
      :title="classDialog.id ? '编辑概念类' : '新建概念类'"
      width="460px"
    >
      <el-form
        ref="classFormRef"
        :model="classDialog.form"
        :rules="classRules"
        label-width="84px"
      >
        <el-form-item
          label="编码"
          prop="code"
        >
          <el-input
            v-model="classDialog.form.code"
            :disabled="!!classDialog.id"
            placeholder="字母开头，如 Person"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="classDialog.form.name"
            maxlength="128"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="classDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="classDialog.saving"
          @click="saveClass"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="propDrawer.visible"
      :title="`属性定义 · ${propDrawer.className}`"
      size="580px"
    >
      <div
        v-if="hasPermission('kb:ontology:edit') && isEditableStatus(propDrawer.status)"
        class="toolbar"
      >
        <el-button
          type="primary"
          size="small"
          :icon="Plus"
          @click="openPropDialog()"
        >
          新增属性
        </el-button>
      </div>
      <el-table
        v-loading="propDrawer.loading"
        :data="propDrawer.list"
        class="tm-table"
      >
        <el-table-column
          prop="code"
          label="编码"
          width="120"
        />
        <el-table-column
          prop="name"
          label="名称"
          min-width="120"
        />
        <el-table-column
          prop="dataType"
          label="类型"
          width="110"
        />
        <el-table-column
          label="必填"
          width="70"
          align="center"
        >
          <template #default="{ row }">
            {{ row.isRequired ? '是' : '否' }}
          </template>
        </el-table-column>
        <el-table-column
          v-if="hasPermission('kb:ontology:edit') && isEditableStatus(propDrawer.status)"
          label="操作"
          width="120"
        >
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              @click="openPropDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              link
              type="danger"
              @click="removeProp(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <el-dialog
      v-model="propDialog.visible"
      :title="propDialog.id ? '编辑属性' : '新增属性'"
      width="460px"
    >
      <el-form
        ref="propFormRef"
        :model="propDialog.form"
        :rules="propRules"
        label-width="84px"
      >
        <el-form-item
          label="编码"
          prop="code"
        >
          <el-input
            v-model="propDialog.form.code"
            :disabled="!!propDialog.id"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="propDialog.form.name"
            maxlength="128"
          />
        </el-form-item>
        <el-form-item
          label="类型"
          prop="dataType"
        >
          <el-select
            v-model="propDialog.form.dataType"
            style="width: 100%"
          >
            <el-option
              v-for="t in DATA_TYPES"
              :key="t"
              :label="t"
              :value="t"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="必填">
          <el-switch v-model="propDialog.form.isRequired" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="propDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="propDialog.saving"
          @click="saveProp"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="relDialog.visible"
      :title="relDialog.id ? '编辑关系' : '新建关系'"
      width="480px"
    >
      <el-form
        ref="relFormRef"
        :model="relDialog.form"
        :rules="relRules"
        label-width="96px"
      >
        <el-form-item
          label="源概念类"
          prop="sourceClassId"
        >
          <el-select
            v-model="relDialog.form.sourceClassId"
            :disabled="!!relDialog.id"
            style="width: 100%"
          >
            <el-option
              v-for="c in flatClasses"
              :key="c.id"
              :label="`${c.name} (${c.code})`"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="目标概念类"
          prop="targetClassId"
        >
          <el-select
            v-model="relDialog.form.targetClassId"
            style="width: 100%"
          >
            <el-option
              v-for="c in flatClasses"
              :key="c.id"
              :label="`${c.name} (${c.code})`"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="关系编码"
          prop="code"
        >
          <el-input
            v-model="relDialog.form.code"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item
          label="关系名称"
          prop="name"
        >
          <el-input
            v-model="relDialog.form.name"
            maxlength="128"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="relDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="relDialog.saving"
          @click="saveRel"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="historyDialog.visible"
      title="审批历史"
      width="580px"
    >
      <el-table
        :data="historyDialog.list"
        empty-text="暂无审批记录"
      >
        <el-table-column
          prop="action"
          label="动作"
          width="100"
        />
        <el-table-column
          label="状态变更"
          width="170"
        >
          <template #default="{ row }">
            {{ row.fromStatus }} → {{ row.toStatus }}
          </template>
        </el-table-column>
        <el-table-column
          prop="comment"
          label="意见"
          min-width="150"
        >
          <template #default="{ row }">
            {{ row.comment || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="createdAt"
          label="时间"
          width="160"
        >
          <template #default="{ row }">
            {{ formatDateTime(row.createdAt) }}
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, RefreshLeft } from '@element-plus/icons-vue';
import {
  approveBiz,
  createOntClass,
  createOntProperty,
  createOntRelation,
  deleteOntClass,
  deleteOntProperty,
  deleteOntRelation,
  getApprovalHistory,
  getOntClassTree,
  getOntProperties,
  getOntRelations,
  rejectBiz,
  submitApproval,
  updateOntClass,
  updateOntProperty,
  updateOntRelation
} from '@web/shared/src/api/kb/index.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';
import { DATA_TYPES, isEditableStatus, statusMeta } from '../utils/status';

const activeTab = ref('classes');
const loading = ref(false);
const classTree = ref([]);
const relLoading = ref(false);
const relations = ref([]);

const flatClasses = computed(() => {
  const out = [];
  const walk = (nodes) => {
    for (const n of nodes || []) {
      out.push(n);
      if (n.children?.length) walk(n.children);
    }
  };
  walk(classTree.value);
  return out;
});
const className = (id) => flatClasses.value.find((c) => c.id === id)?.name || String(id);

const classFormRef = ref();
const classDialog = reactive({ visible: false, saving: false, id: null, form: { parentId: 0, code: '', name: '' } });
const classRules = {
  code: [{ required: true, message: '请输入编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }]
};

const propDrawer = reactive({ visible: false, loading: false, classId: null, className: '', status: 'DRAFT', list: [] });
const propFormRef = ref();
const propDialog = reactive({
  visible: false,
  saving: false,
  id: null,
  form: { code: '', name: '', dataType: 'STRING', isRequired: false }
});
const propRules = {
  code: [{ required: true, message: '请输入编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }]
};

const relFormRef = ref();
const relDialog = reactive({
  visible: false,
  saving: false,
  id: null,
  form: { sourceClassId: null, targetClassId: null, code: '', name: '' }
});
const relRules = {
  sourceClassId: [{ required: true, message: '请选择源概念类', trigger: 'change' }],
  targetClassId: [{ required: true, message: '请选择目标概念类', trigger: 'change' }],
  code: [{ required: true, message: '请输入关系编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入关系名称', trigger: 'blur' }]
};

const historyDialog = reactive({ visible: false, list: [] });

async function loadClasses() {
  loading.value = true;
  try {
    const res = await getOntClassTree();
    classTree.value = res.data || [];
  } finally {
    loading.value = false;
  }
}

async function loadRelations() {
  relLoading.value = true;
  try {
    const res = await getOntRelations();
    relations.value = res.data || [];
  } finally {
    relLoading.value = false;
  }
}

function openClassDialog(parentId, row) {
  classDialog.id = row?.id || null;
  classDialog.form = {
    parentId: row ? row.parentId : parentId,
    code: row?.code || '',
    name: row?.name || ''
  };
  classDialog.visible = true;
}

async function saveClass() {
  await classFormRef.value.validate();
  classDialog.saving = true;
  try {
    if (classDialog.id) {
      await updateOntClass(classDialog.id, classDialog.form);
    } else {
      await createOntClass(classDialog.form);
    }
    ElMessage.success('保存成功');
    classDialog.visible = false;
    loadClasses();
  } finally {
    classDialog.saving = false;
  }
}

async function removeClass(row) {
  await ElMessageBox.confirm(`确认删除概念类「${row.name}」？`, '提示', { type: 'warning' });
  await deleteOntClass(row.id);
  ElMessage.success('已删除');
  loadClasses();
}

async function submitClass(row) {
  await submitApproval('ONTOLOGY', row.id, '提交审批');
  ElMessage.success('已提交审批');
  loadClasses();
}

async function approveClass(row) {
  await approveBiz('ONTOLOGY', row.id, '审批通过');
  ElMessage.success('已通过');
  loadClasses();
}

async function rejectClass(row) {
  const { value } = await ElMessageBox.prompt('请输入驳回原因', '驳回本体类', {
    inputValidator: (v) => (v && v.trim() ? true : '驳回意见不能为空')
  });
  await rejectBiz('ONTOLOGY', row.id, value);
  ElMessage.success('已驳回');
  loadClasses();
}

async function openHistory(row) {
  const res = await getApprovalHistory('ONTOLOGY', row.id);
  historyDialog.list = res.data || [];
  historyDialog.visible = true;
}

async function openProps(row) {
  propDrawer.classId = row.id;
  propDrawer.className = row.name;
  propDrawer.status = row.approvalStatus;
  propDrawer.visible = true;
  await refreshProps();
}

async function refreshProps() {
  propDrawer.loading = true;
  try {
    const res = await getOntProperties(propDrawer.classId);
    propDrawer.list = res.data || [];
  } finally {
    propDrawer.loading = false;
  }
}

function openPropDialog(row) {
  propDialog.id = row?.id || null;
  propDialog.form = {
    code: row?.code || '',
    name: row?.name || '',
    dataType: row?.dataType || 'STRING',
    isRequired: !!row?.isRequired
  };
  propDialog.visible = true;
}

async function saveProp() {
  await propFormRef.value.validate();
  propDialog.saving = true;
  try {
    if (propDialog.id) {
      await updateOntProperty(propDialog.id, propDialog.form);
    } else {
      await createOntProperty(propDrawer.classId, propDialog.form);
    }
    ElMessage.success('保存成功');
    propDialog.visible = false;
    await refreshProps();
  } finally {
    propDialog.saving = false;
  }
}

async function removeProp(row) {
  await ElMessageBox.confirm(`确认删除属性「${row.name}」？`, '提示', { type: 'warning' });
  await deleteOntProperty(row.id);
  ElMessage.success('已删除');
  await refreshProps();
}

function openRelDialog(row) {
  relDialog.id = row?.id || null;
  relDialog.form = {
    sourceClassId: row?.sourceClassId ?? null,
    targetClassId: row?.targetClassId ?? null,
    code: row?.code || '',
    name: row?.name || ''
  };
  relDialog.visible = true;
}

async function saveRel() {
  await relFormRef.value.validate();
  relDialog.saving = true;
  try {
    if (relDialog.id) {
      await updateOntRelation(relDialog.id, relDialog.form);
    } else {
      await createOntRelation(relDialog.form);
    }
    ElMessage.success('保存成功');
    relDialog.visible = false;
    loadRelations();
  } finally {
    relDialog.saving = false;
  }
}

async function removeRel(row) {
  await ElMessageBox.confirm(`确认删除关系「${row.name}」？`, '提示', { type: 'warning' });
  await deleteOntRelation(row.id);
  ElMessage.success('已删除');
  loadRelations();
}

onMounted(async () => {
  await loadClasses();
  await loadRelations();
});
</script>

<style scoped>
.toolbar { margin-bottom: 12px; display: flex; gap: 8px; }
</style>
