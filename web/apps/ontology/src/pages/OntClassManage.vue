<template>
  <AiDesktopOnlyNotice
    v-if="isMobile"
    title="本体类与关系图谱建议在桌面端使用"
    description="本体建模包含关系拓扑图谱与三绑定多栏配置，移动端暂不支持编辑，请在桌面端（≥768px）打开。"
  />
  <div v-else class="ont-page tm-page">
    <header class="ont-header ont-card">
      <div>
        <h2 class="ont-title">本体类与关系图谱</h2>
        <p class="ont-subtitle">统一管理平台公共基线与租户扩展概念、指标口径及三绑定</p>
      </div>
      <div class="ont-actions">
        <el-button class="ai-btn-secondary" :icon="Camera" @click="openSnapshotDrawer">
          发布快照与回滚
        </el-button>
        <el-button class="ai-btn-primary" :icon="Plus" @click="openClassDialog(null)">
          新建本体类
        </el-button>
      </div>
    </header>

    <div class="ont-workspace">
      <!-- 左侧：类树 -->
      <aside class="ont-tree-panel ont-card" v-loading="loadingTree">
        <div class="ont-panel-head">
          <el-input
            v-model="treeKeyword"
            placeholder="检索类编码或名称"
            clearable
            size="small"
          />
        </div>
        <el-tree
          :data="filteredTree"
          node-key="id"
          default-expand-all
          highlight-current
          :props="{ label: 'name', children: 'children' }"
          @node-click="onSelectClass"
        >
          <template #default="{ data }">
            <div class="ont-tree-node">
              <span class="ont-node-name">{{ data.name }}</span>
              <span class="ont-pill" :class="data.isPlatformBase ? 'is-base' : 'is-tenant'">
                {{ data.isPlatformBase ? '基线' : '扩展' }}
              </span>
            </div>
          </template>
        </el-tree>
      </aside>

      <!-- 中间：ECharts 关系拓扑 -->
      <section class="ont-graph-panel ont-card">
        <div class="ont-panel-head">
          <span class="ont-panel-title">概念关系拓扑</span>
          <div class="ont-actions">
            <el-button class="ai-btn-ghost" size="small" @click="openRelationDialog">
              新增关系
            </el-button>
            <el-button
              v-if="selectedClass"
              class="ai-btn-secondary"
              size="small"
              @click="openClassDialog(selectedClass)"
            >
              编辑类
            </el-button>
            <el-button
              v-if="selectedClass"
              class="ai-btn-danger-soft"
              size="small"
              @click="confirmDeleteClass(selectedClass)"
            >
              停用类
            </el-button>
          </div>
        </div>
        <div ref="graphRef" class="ont-graph-canvas" />
      </section>

      <!-- 右侧：4 Tab 玻璃拟态详情抽屉区 -->
      <aside class="ont-detail-panel ont-card ai-glass-surface">
        <div v-if="!selectedClass" class="ont-empty">
          请在左侧或拓扑图中选择一个本体类
        </div>
        <template v-else>
          <div class="ont-detail-head">
            <div>
              <strong>{{ selectedClass.name }}</strong>
              <span class="ont-code-badge">{{ selectedClass.code }}</span>
            </div>
            <el-button class="ai-btn-ghost" size="small" @click="refreshDetail">刷新</el-button>
          </div>
          <el-tabs v-model="activeTab" class="ont-tabs">
            <el-tab-pane label="属性与指标" name="props">
              <div class="ont-tab-bar">
                <el-button class="ai-btn-primary" size="small" @click="openPropDialog(null)">
                  新增属性/指标
                </el-button>
              </div>
              <el-table :data="properties" size="small" class="ont-table">
                <el-table-column prop="code" label="编码" min-width="95" />
                <el-table-column prop="name" label="名称" min-width="95" />
                <el-table-column label="类型" width="84">
                  <template #default="{ row }">
                    <span class="ont-pill">{{ row.propertyKind || 'ATTRIBUTE' }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="110">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openPropDialog(row)">编辑</el-button>
                    <el-button link type="danger" size="small" @click="removeProp(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <el-tab-pane label="数据绑定" name="data">
              <div class="ont-tab-bar">
                <el-button class="ai-btn-primary" size="small" @click="openDataDialog">
                  绑定库表
                </el-button>
              </div>
              <el-table :data="dataBindings" size="small" class="ont-table">
                <el-table-column prop="sourceService" label="来源服务" width="110" />
                <el-table-column prop="datasetOrTable" label="表/数据集" min-width="110" />
                <el-table-column prop="driftStatus" label="状态" width="82" />
                <el-table-column label="操作" width="70">
                  <template #default="{ row }">
                    <el-button link type="danger" size="small" @click="removeDataBinding(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <el-tab-pane label="知识绑定" name="kb">
              <div class="ont-tab-bar">
                <el-button class="ai-btn-primary" size="small" @click="openKbDialog">
                  绑定知识
                </el-button>
              </div>
              <el-table :data="kbBindings" size="small" class="ont-table">
                <el-table-column prop="targetType" label="类型" width="105" />
                <el-table-column prop="targetId" label="目标ID" min-width="95" />
                <el-table-column prop="bindingWeight" label="权重" width="66" />
                <el-table-column label="操作" width="70">
                  <template #default="{ row }">
                    <el-button link type="danger" size="small" @click="removeKbBinding(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <el-tab-pane label="可执行动作" name="actions">
              <div class="ont-tab-bar">
                <el-button class="ai-btn-primary" size="small" @click="openActionDialog">
                  绑定动作
                </el-button>
              </div>
              <el-table :data="actions" size="small" class="ont-table">
                <el-table-column prop="actionName" label="动作名称" min-width="100" />
                <el-table-column prop="targetType" label="目标" width="70" />
                <el-table-column prop="targetCode" label="编码" min-width="95" />
                <el-table-column label="操作" width="70">
                  <template #default="{ row }">
                    <el-button link type="danger" size="small" @click="removeAction(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </template>
      </aside>
    </div>

    <!-- 新增/编辑本体类弹窗 -->
    <el-drawer v-model="classDialogVisible" :title="classForm.id ? '编辑本体类' : '新建本体类'" size="min(92vw, 480px)" class="ai-drawer">
      <el-form ref="classFormRef" :model="classForm" :rules="classRules" label-width="96px">
        <el-form-item label="类编码" prop="code">
          <el-input v-model="classForm.code" :disabled="Boolean(classForm.id)" placeholder="如 order" />
        </el-form-item>
        <el-form-item label="类名称" prop="name">
          <el-input v-model="classForm.name" placeholder="如 企业订单" />
        </el-form-item>
        <el-form-item label="同义词 JSON">
          <el-input v-model="classForm.aliasesJson" placeholder='["销售订单","Order"]' />
        </el-form-item>
        <el-form-item label="公共基线">
          <el-switch v-model="classForm.isPlatformBase" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="classDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" :loading="saving" @click="submitClass">保存</el-button>
      </template>
    </el-drawer>

    <!-- 新增/编辑属性与指标弹窗 -->
    <el-drawer v-model="propDialogVisible" :title="propForm.id ? '编辑属性/指标' : '新增属性/指标'" size="min(92vw, 500px)" class="ai-drawer">
      <el-form ref="propFormRef" :model="propForm" :rules="propRules" label-width="96px">
        <el-form-item label="属性编码" prop="code">
          <el-input v-model="propForm.code" :disabled="Boolean(propForm.id)" />
        </el-form-item>
        <el-form-item label="属性名称" prop="name">
          <el-input v-model="propForm.name" />
        </el-form-item>
        <el-form-item label="类型" prop="propertyKind">
          <el-select v-model="propForm.propertyKind" style="width: 100%">
            <el-option label="普通属性 (ATTRIBUTE)" value="ATTRIBUTE" />
            <el-option label="业务指标 (METRIC)" value="METRIC" />
          </el-select>
        </el-form-item>
        <el-form-item label="数据类型" prop="dataType">
          <el-select v-model="propForm.dataType" style="width: 100%">
            <el-option v-for="t in ['STRING','INT','DECIMAL','BOOLEAN','DATE','DATETIME']" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="propForm.propertyKind === 'METRIC'" label="指标口径公式">
          <el-input v-model="propForm.metricFormula" placeholder="如 SUM(amount)" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="propDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" :loading="saving" @click="submitProp">保存</el-button>
      </template>
    </el-drawer>

    <!-- 关系弹窗 -->
    <el-drawer v-model="relDialogVisible" title="新增本体关系" size="min(92vw, 460px)" class="ai-drawer">
      <el-form :model="relForm" label-width="96px">
        <el-form-item label="源概念类">
          <el-select v-model="relForm.sourceClassId" style="width: 100%">
            <el-option v-for="c in flatClasses" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标概念类">
          <el-select v-model="relForm.targetClassId" style="width: 100%">
            <el-option v-for="c in flatClasses" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关系编码">
          <el-input v-model="relForm.code" placeholder="如 belongs_to" />
        </el-form-item>
        <el-form-item label="关系名称">
          <el-input v-model="relForm.name" placeholder="如 归属于" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="relDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" @click="submitRelation">创建</el-button>
      </template>
    </el-drawer>

    <!-- 数据/知识/动作绑定弹窗 -->
    <el-drawer v-model="dataDialogVisible" title="新增数据绑定" size="min(92vw, 480px)" class="ai-drawer">
      <el-form :model="dataForm" label-width="96px">
        <el-form-item label="来源服务">
          <el-select v-model="dataForm.sourceService" style="width: 100%">
            <el-option label="data-warehouse" value="data-warehouse" />
            <el-option label="monitor-service" value="monitor-service" />
            <el-option label="admin-api" value="admin-api" />
          </el-select>
        </el-form-item>
        <el-form-item label="表/数据集"><el-input v-model="dataForm.datasetOrTable" /></el-form-item>
        <el-form-item label="主键字段"><el-input v-model="dataForm.primaryKeyField" /></el-form-item>
        <el-form-item label="展示字段"><el-input v-model="dataForm.displayField" /></el-form-item>
        <el-form-item label="行权限字段"><el-input v-model="dataForm.rowScopeField" placeholder="dept_id / owner_id" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="dataDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" @click="submitDataBinding">保存</el-button>
      </template>
    </el-drawer>

    <el-drawer v-model="kbDialogVisible" title="新增知识绑定" size="min(92vw, 440px)" class="ai-drawer">
      <el-form :model="kbForm" label-width="90px">
        <el-form-item label="目标类型">
          <el-select v-model="kbForm.targetType" style="width: 100%">
            <el-option label="KB_SPACE" value="KB_SPACE" />
            <el-option label="KB_DOCUMENT" value="KB_DOCUMENT" />
            <el-option label="KB_WIKI" value="KB_WIKI" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标 ID"><el-input-number v-model="kbForm.targetId" :min="1" style="width: 100%" /></el-form-item>
        <el-form-item label="权重"><el-input-number v-model="kbForm.bindingWeight" :min="0.1" :max="10" :step="0.5" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="kbDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" @click="submitKbBinding">保存</el-button>
      </template>
    </el-drawer>

    <el-drawer v-model="actionDialogVisible" title="新增可执行动作" size="min(92vw, 480px)" class="ai-drawer">
      <el-form :model="actionForm" label-width="96px">
        <el-form-item label="动作编码"><el-input v-model="actionForm.actionCode" /></el-form-item>
        <el-form-item label="动作名称"><el-input v-model="actionForm.actionName" /></el-form-item>
        <el-form-item label="目标类型">
          <el-select v-model="actionForm.targetType" style="width: 100%">
            <el-option label="TOOL" value="TOOL" />
            <el-option label="SKILL" value="SKILL" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标编码"><el-input v-model="actionForm.targetCode" /></el-form-item>
        <el-form-item label="所需权限"><el-input v-model="actionForm.requiredPermCode" /></el-form-item>
        <el-form-item label="人工确认"><el-switch v-model="actionForm.requireApproval" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button class="ai-btn-secondary" @click="actionDialogVisible = false">取消</el-button>
        <el-button class="ai-btn-primary" @click="submitAction">保存</el-button>
      </template>
    </el-drawer>

    <!-- 发布快照与回滚抽屉 -->
    <el-drawer v-model="snapshotDrawerVisible" title="本体版本快照与回滚" size="480px" class="ont-drawer">
      <div class="ont-snap-bar">
        <el-input v-model="versionTag" placeholder="输入版本标签，如 v1.2.0" />
        <el-button class="ai-btn-primary" :loading="saving" @click="publishSnapshot">发布快照</el-button>
      </div>
      <el-table :data="snapshots" size="small" class="ont-table">
        <el-table-column prop="versionTag" label="版本标签" width="120" />
        <el-table-column prop="createdAt" label="发布时间" min-width="150" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="warning" size="small" @click="rollbackSnapshot(row)">回滚</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { Camera, Plus } from '@element-plus/icons-vue';
import echarts from '@web/shared/src/utils/echarts';
import { notifyError, notifySuccess } from '@web/shared/utils/notify';
import { AiDesktopOnlyNotice, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import { scrollToFirstFormError } from '@web/shared/utils/formUX';
import {
  createOntClass,
  createOntProperty,
  createOntRelation,
  deleteDataBinding,
  deleteKnowledgeBinding,
  deleteOntAction,
  deleteOntClass,
  deleteOntProperty,
  getClassImpact,
  getOntClassTree,
  listDataBindings,
  listKnowledgeBindings,
  listOntActions,
  listOntProperties,
  listOntRelations,
  listOntSnapshots,
  publishOntSnapshot,
  rollbackOntSnapshot,
  saveDataBinding,
  saveKnowledgeBinding,
  saveOntAction,
  updateOntClass,
  updateOntProperty
} from '@web/shared/src/api/ontology';

const loadingTree = ref(false);
const saving = ref(false);
const treeKeyword = ref('');
const classTree = ref([]);
const relations = ref([]);
const selectedClass = ref(null);
const activeTab = ref('props');

const properties = ref([]);
const dataBindings = ref([]);
const kbBindings = ref([]);
const actions = ref([]);
const snapshots = ref([]);

const graphRef = ref(null);
let graphChart = null;

const classDialogVisible = ref(false);
const classFormRef = ref(null);
const classForm = reactive({ id: null, parentId: 0, code: '', name: '', aliasesJson: '[]', isPlatformBase: false });
const classRules = {
  code: [{ required: true, message: '请输入类编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入类名称', trigger: 'blur' }]
};

const propDialogVisible = ref(false);
const propFormRef = ref(null);
const propForm = reactive({ id: null, classId: null, code: '', name: '', dataType: 'STRING', propertyKind: 'ATTRIBUTE', metricFormula: '' });
const propRules = {
  code: [{ required: true, message: '请输入属性编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入属性名称', trigger: 'blur' }]
};

const relDialogVisible = ref(false);
const relForm = reactive({ sourceClassId: null, targetClassId: null, code: '', name: '' });

const dataDialogVisible = ref(false);
const dataForm = reactive({ sourceService: 'data-warehouse', datasetOrTable: '', primaryKeyField: 'id', displayField: 'name', rowScopeField: '' });

const kbDialogVisible = ref(false);
const kbForm = reactive({ targetType: 'KB_SPACE', targetId: 1, bindingWeight: 1.5 });

const actionDialogVisible = ref(false);
const actionForm = reactive({ actionCode: '', actionName: '', targetType: 'TOOL', targetCode: '', requiredPermCode: '', requireApproval: false });

const snapshotDrawerVisible = ref(false);
const versionTag = ref('');

const flatClasses = computed(() => {
  const res = [];
  const walk = (nodes) => {
    for (const n of nodes || []) {
      res.push(n);
      if (n.children?.length) walk(n.children);
    }
  };
  walk(classTree.value);
  return res;
});

const filteredTree = computed(() => {
  const kw = treeKeyword.value.trim().toLowerCase();
  if (!kw) return classTree.value;
  return flatClasses.value.filter(
    (c) => c.name?.toLowerCase().includes(kw) || c.code?.toLowerCase().includes(kw)
  );
});

async function loadAll() {
  loadingTree.value = true;
  try {
    const [treeRes, relRes] = await Promise.all([getOntClassTree(), listOntRelations(null)]);
    classTree.value = treeRes.data || [];
    relations.value = relRes.data || [];
    if (!selectedClass.value && flatClasses.value.length) {
      await onSelectClass(flatClasses.value[0]);
    }
    await nextTick();
    renderGraph();
  } catch (err) {
    notifyError(err?.message || '加载本体图谱失败');
  } finally {
    loadingTree.value = false;
  }
}

async function onSelectClass(node) {
  selectedClass.value = node;
  await refreshDetail();
}

async function refreshDetail() {
  if (!selectedClass.value) return;
  const cid = selectedClass.value.id;
  try {
    const [p, d, k, a] = await Promise.all([
      listOntProperties(cid),
      listDataBindings(cid),
      listKnowledgeBindings(cid),
      listOntActions(cid)
    ]);
    properties.value = p.data || [];
    dataBindings.value = d.data || [];
    kbBindings.value = k.data || [];
    actions.value = a.data || [];
  } catch (err) {
    notifyError(err?.message || '加载类详情失败');
  }
}

function renderGraph() {
  if (!graphRef.value) return;
  if (!graphChart) {
    graphChart = echarts.init(graphRef.value);
    graphChart.on('click', (params) => {
      if (params.dataType === 'node') {
        const hit = flatClasses.value.find((c) => String(c.id) === String(params.data.id));
        if (hit) onSelectClass(hit);
      }
    });
  }
  const nodes = flatClasses.value.map((c) => ({
    id: String(c.id),
    name: c.name,
    symbolSize: c.isPlatformBase ? 44 : 36,
    itemStyle: {
      borderWidth: 2
    }
  }));
  const links = (relations.value || []).map((r) => ({
    source: String(r.sourceClassId),
    target: String(r.targetClassId),
    label: { show: true, formatter: r.name }
  }));
  graphChart.setOption({
    tooltip: {},
    series: [{
      type: 'graph',
      layout: 'force',
      roam: true,
      draggable: true,
      label: { show: true, position: 'bottom' },
      edgeSymbol: ['none', 'arrow'],
      force: { repulsion: 260, edgeLength: 120 },
      data: nodes,
      links
    }]
  });
}

function openClassDialog(row) {
  Object.assign(classForm, row
    ? { id: row.id, parentId: row.parentId || 0, code: row.code, name: row.name, aliasesJson: row.aliasesJson || '[]', isPlatformBase: Boolean(row.isPlatformBase) }
    : { id: null, parentId: 0, code: '', name: '', aliasesJson: '[]', isPlatformBase: false });
  classDialogVisible.value = true;
}

async function confirmImpactBeforeChange(classCode, actionText) {
  try {
    const res = await getClassImpact(classCode);
    const impact = res.data;
    const count = impact?.totalImpactCount || 0;
    await ElMessageBox.confirm(
      `该操作将影响 ${count} 项下游绑定（数据 ${impact?.dataBindings?.length || 0} / 知识 ${impact?.knowledgeBindings?.length || 0} / 动作 ${impact?.actions?.length || 0} / 关系 ${impact?.relations?.length || 0}），确认继续${actionText}？`,
      '影响面预警',
      { type: 'warning', confirmButtonText: '确认继续', cancelButtonText: '取消' }
    );
    return true;
  } catch {
    return false;
  }
}

async function submitClass() {
  const valid = await classFormRef.value?.validate().catch(() => false);
  if (!valid) {
    scrollToFirstFormError(classFormRef.value);
    return;
  }
  if (classForm.id) {
    const ok = await confirmImpactBeforeChange(classForm.code, '更新本体类');
    if (!ok) return;
  }
  saving.value = true;
  try {
    if (classForm.id) {
      await updateOntClass({ ...classForm });
      notifySuccess('本体类已更新');
    } else {
      await createOntClass({ ...classForm });
      notifySuccess('本体类已创建');
    }
    classDialogVisible.value = false;
    await loadAll();
  } catch (err) {
    notifyError(err?.message || '保存失败');
  } finally {
    saving.value = false;
  }
}

async function confirmDeleteClass(row) {
  const ok = await confirmImpactBeforeChange(row.code, `停用「${row.name}」`);
  if (!ok) return;
  await deleteOntClass(row.id);
  notifySuccess('已停用本体类');
  selectedClass.value = null;
  await loadAll();
}

function openPropDialog(row) {
  Object.assign(propForm, row
    ? { id: row.id, classId: row.classId, code: row.code, name: row.name, dataType: row.dataType, propertyKind: row.propertyKind || 'ATTRIBUTE', metricFormula: row.metricFormula || '' }
    : { id: null, classId: selectedClass.value.id, code: '', name: '', dataType: 'STRING', propertyKind: 'ATTRIBUTE', metricFormula: '' });
  propDialogVisible.value = true;
}

async function submitProp() {
  const valid = await propFormRef.value?.validate().catch(() => false);
  if (!valid) return;
  saving.value = true;
  try {
    if (propForm.id) await updateOntProperty({ ...propForm });
    else await createOntProperty({ ...propForm });
    propDialogVisible.value = false;
    notifySuccess('属性已保存');
    await refreshDetail();
  } finally {
    saving.value = false;
  }
}

async function removeProp(row) {
  await deleteOntProperty(row.id);
  notifySuccess('属性已删除');
  await refreshDetail();
}

function openRelationDialog() {
  Object.assign(relForm, { sourceClassId: selectedClass.value?.id || null, targetClassId: null, code: '', name: '' });
  relDialogVisible.value = true;
}

async function submitRelation() {
  await createOntRelation({ ...relForm });
  relDialogVisible.value = false;
  notifySuccess('关系已创建');
  await loadAll();
}

function openDataDialog() {
  Object.assign(dataForm, { sourceService: 'data-warehouse', datasetOrTable: '', primaryKeyField: 'id', displayField: 'name', rowScopeField: '' });
  dataDialogVisible.value = true;
}

async function submitDataBinding() {
  await saveDataBinding({ ...dataForm, classId: selectedClass.value.id });
  dataDialogVisible.value = false;
  notifySuccess('数据绑定已保存');
  await refreshDetail();
}

async function removeDataBinding(row) {
  await deleteDataBinding(row.id);
  await refreshDetail();
}

function openKbDialog() {
  Object.assign(kbForm, { targetType: 'KB_SPACE', targetId: 1, bindingWeight: 1.5 });
  kbDialogVisible.value = true;
}

async function submitKbBinding() {
  await saveKnowledgeBinding({ ...kbForm, classId: selectedClass.value.id });
  kbDialogVisible.value = false;
  notifySuccess('知识绑定已保存');
  await refreshDetail();
}

async function removeKbBinding(row) {
  await deleteKnowledgeBinding(row.id);
  await refreshDetail();
}

function openActionDialog() {
  Object.assign(actionForm, { actionCode: '', actionName: '', targetType: 'TOOL', targetCode: '', requiredPermCode: '', requireApproval: false });
  actionDialogVisible.value = true;
}

async function submitAction() {
  await saveOntAction({ ...actionForm, classId: selectedClass.value.id, description: actionForm.actionName });
  actionDialogVisible.value = false;
  notifySuccess('动作绑定已保存');
  await refreshDetail();
}

async function removeAction(row) {
  await deleteOntAction(row.id);
  await refreshDetail();
}

async function openSnapshotDrawer() {
  snapshotDrawerVisible.value = true;
  const res = await listOntSnapshots();
  snapshots.value = res.data || [];
}

async function publishSnapshot() {
  if (!versionTag.value.trim()) {
    notifyError('请输入版本标签');
    return;
  }
  saving.value = true;
  try {
    await publishOntSnapshot(versionTag.value.trim());
    notifySuccess('快照已发布并广播缓存刷新');
    versionTag.value = '';
    const res = await listOntSnapshots();
    snapshots.value = res.data || [];
  } finally {
    saving.value = false;
  }
}

async function rollbackSnapshot(row) {
  try {
    await ElMessageBox.confirm(`确认回滚至快照 ${row.versionTag}？`, '版本回滚确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await rollbackOntSnapshot(row.id);
  notifySuccess(`已回滚至 ${row.versionTag}`);
  snapshotDrawerVisible.value = false;
  await loadAll();
}

onMounted(loadAll);
onBeforeUnmount(() => {
  graphChart?.dispose();
  graphChart = null;
});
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
  border-radius: var(--ai-radius-card, 0);
  padding: 16px;
  box-shadow: var(--ai-shadow-card);
}

.ont-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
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
  align-items: center;
}

.ont-workspace {
  display: grid;
  grid-template-columns: 260px 1fr 420px;
  gap: 16px;
  min-height: 620px;
}

.ont-panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.ont-panel-title {
  font-weight: 600;
  color: var(--ai-text-primary);
}

.ont-tree-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding-right: 6px;
}

.ont-pill {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  background: var(--ai-bg-soft);
  color: var(--ai-text-secondary);
}

.ont-pill.is-base {
  background: var(--ai-color-primary-bg);
  color: var(--ai-color-primary);
}

.ont-graph-canvas {
  height: 540px;
  width: 100%;
  border-radius: 10px;
  background: var(--ai-bg-subtle);
}

.ont-detail-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.ont-code-badge {
  margin-left: 8px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  background: var(--ai-bg-soft);
  color: var(--ai-text-secondary);
}

.ont-tab-bar {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 8px;
}

.ont-snap-bar {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
}

.ont-empty {
  color: var(--ai-text-secondary);
  text-align: center;
  padding: 48px 0;
}

@media (width <= 1200px) {
  .ont-workspace {
    grid-template-columns: 1fr;
  }
}
</style>
