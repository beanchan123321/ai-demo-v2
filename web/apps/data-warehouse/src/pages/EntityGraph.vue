<template>
  <div class="entity-graph-page tm-page">
    <el-card
      shadow="never"
      class="tm-card entity-shell-card"
    >
      <!-- 顶栏 -->
      <div class="entity-topbar">
        <div class="topbar-left">
          <el-select
            v-model="selectedTypeId"
            placeholder="选择实体类型"
            style="width: 190px"
            @change="handleTypeChange"
          >
            <el-option
              v-for="item in entityTypes"
              :key="item.id"
              :label="`${item.name} (${item.code})`"
              :value="item.id"
            />
          </el-select>
          <el-button @click="openTypeManager">
            类型管理
          </el-button>
          <el-input
            v-model="keyword"
            placeholder="搜索标准实体或别名"
            clearable
            style="width: 220px"
            @keyup.enter="refreshWorkspace"
            @clear="refreshWorkspace"
          />
          <el-button @click="refreshWorkspace">
            查询
          </el-button>
        </div>

        <div class="topbar-right">
          <el-tag
            size="small"
            type="info"
            effect="plain"
            class="cache-hint-tag"
          >
            变更缓存最长 60s 全局生效
          </el-tag>
          <el-button
            :loading="scanPolling"
            :disabled="!selectedTypeId"
            @click="handleScan"
          >
            {{ scanProgressText }}
          </el-button>
          <el-button
            :loading="suggestLoading === 'rule'"
            :disabled="!selectedTypeId"
            @click="handleSuggest(false)"
          >
            规则推荐
          </el-button>
          <el-button
            type="primary"
            plain
            :loading="suggestLoading === 'ai'"
            :disabled="!selectedTypeId"
            @click="handleSuggest(true)"
          >
            AI 推荐
          </el-button>
          <el-button @click="openChangelog">
            审计日志
          </el-button>
        </div>
      </div>

      <!-- 主页签：数据图谱 / 字段绑定 -->
      <el-tabs
        v-model="activeTab"
        class="entity-tabs"
        @tab-change="handleTabChange"
      >
        <el-tab-pane
          label="数据图谱"
          name="graph"
        >
          <div class="three-col-layout">
            <!-- 左栏：标准实体列表 -->
            <section class="panel-col left-col">
              <div class="col-header">
                <span class="col-title">标准实体（{{ entityTotal }}）</span>
                <div class="col-actions">
                  <el-button
                    type="primary"
                    size="small"
                    :disabled="!selectedTypeId"
                    @click="openEntityDialog()"
                  >
                    新建
                  </el-button>
                </div>
              </div>

              <div
                v-loading="loadingEntities"
                class="entity-list-scroll"
              >
                <el-empty
                  v-if="!entities.length"
                  description="暂无标准实体"
                  :image-size="60"
                />
                <div
                  v-for="item in entities"
                  :key="item.id"
                  class="entity-row"
                  :class="{ active: selectedEntityId === item.id }"
                  @click="selectEntity(item)"
                >
                  <div class="entity-row-main">
                    <div class="entity-name">
                      {{ item.canonicalName }}
                    </div>
                    <div class="entity-meta">
                      <span>别名 {{ item.aliasCount || 0 }}</span>
                      <span>出现 {{ item.occurrenceCount || 0 }} 处</span>
                    </div>
                  </div>
                  <div
                    class="entity-row-ops"
                    @click.stop
                  >
                    <el-button
                      link
                      size="small"
                      type="primary"
                      @click="openEntityDialog(item)"
                    >
                      编辑
                    </el-button>
                    <el-button
                      link
                      size="small"
                      @click="openMergeDialog(item)"
                    >
                      合并
                    </el-button>
                    <el-button
                      link
                      size="small"
                      @click="openSplitDialog(item)"
                    >
                      拆分
                    </el-button>
                    <el-button
                      link
                      size="small"
                      type="danger"
                      @click="handleDeleteEntity(item)"
                    >
                      删除
                    </el-button>
                  </div>
                </div>
              </div>
            </section>

            <!-- 中栏：三层拓扑图（ECharts 6 graph） -->
            <section class="panel-col center-col">
              <div class="col-header">
                <span class="col-title">
                  三层对齐拓扑
                  <small
                    v-if="selectedEntityName"
                    class="sub-hint"
                  >· {{ selectedEntityName }}</small>
                </span>
                <div class="col-actions">
                  <el-button
                    v-if="selectedEntityId"
                    size="small"
                    @click="openManualAliasDialog"
                  >
                    添加别名
                  </el-button>
                  <el-button
                    v-if="selectedEntityId"
                    link
                    size="small"
                    @click="clearSelectedEntity"
                  >
                    查看全部
                  </el-button>
                </div>
              </div>

              <div class="graph-legend">
                <span><i class="dot dot-entity" />标准实体</span>
                <span><i class="dot dot-alias" />已确认别名（实线）</span>
                <span><i class="dot dot-candidate" />候选别名（虚线）</span>
                <span><i class="dot dot-occ" />数据集.字段（含行数）</span>
              </div>

              <div
                v-loading="loadingGraph"
                class="graph-canvas-wrap"
              >
                <div
                  ref="graphRef"
                  class="graph-canvas"
                />
                <div
                  v-if="!loadingGraph && !graphNodesCount"
                  class="graph-empty-overlay"
                >
                  <el-empty
                    description="当前筛选下暂无图谱节点"
                    :image-size="72"
                  />
                </div>
              </div>
            </section>

            <!-- 右栏：待确认候选队列 -->
            <section class="panel-col right-col">
              <div class="col-header">
                <span class="col-title">待确认候选（{{ candidateTotal }}）</span>
                <el-button
                  link
                  size="small"
                  @click="loadCandidates"
                >
                  刷新
                </el-button>
              </div>

              <div
                v-loading="loadingCandidates"
                class="candidate-list-scroll"
              >
                <el-empty
                  v-if="!candidates.length"
                  description="暂无待审核候选"
                  :image-size="60"
                />
                <div
                  v-for="cand in candidates"
                  :key="cand.id"
                  class="candidate-card"
                >
                  <div class="cand-top">
                    <span class="cand-alias">{{ cand.aliasText }}</span>
                    <el-tag
                      size="small"
                      effect="plain"
                    >
                      {{ formatConfidence(cand.confidence) }}
                    </el-tag>
                  </div>
                  <div class="cand-target">
                    <template v-if="cand.entityId">
                      归属实体：<strong>{{ cand.canonicalName || cand.entityId }}</strong>
                    </template>
                    <template v-else>
                      建议新建：<strong>{{ cand.suggestedEntityName || cand.aliasText }}</strong>
                    </template>
                  </div>
                  <div
                    v-if="cand.reason"
                    class="cand-reason"
                  >
                    {{ cand.reason }}
                  </div>
                  <div class="cand-actions">
                    <el-button
                      size="small"
                      type="primary"
                      plain
                      @click="handleConfirmCandidate(cand)"
                    >
                      {{ cand.entityId ? '确认' : '新建并确认' }}
                    </el-button>
                    <el-button
                      size="small"
                      @click="openReassignDialog(cand)"
                    >
                      改挂
                    </el-button>
                    <el-button
                      size="small"
                      type="danger"
                      plain
                      @click="handleRejectCandidate(cand)"
                    >
                      驳回
                    </el-button>
                  </div>
                </div>
              </div>
            </section>
          </div>
        </el-tab-pane>

        <el-tab-pane
          label="字段绑定"
          name="bindings"
        >
          <div class="binding-toolbar">
            <el-button
              type="primary"
              @click="openBindingDialog"
            >
              新增字段绑定
            </el-button>
            <el-button @click="loadBindings">
              刷新
            </el-button>
            <span class="binding-tip">仅支持绑定物理字段（计算字段不可绑定），绑定后查询自动按标准实体对齐。</span>
          </div>
          <el-table
            v-loading="loadingBindings"
            :data="bindings"
            class="tm-table ai-table"
          >
            <template #empty>
              <el-empty
                description="暂无字段绑定"
                :image-size="72"
              />
            </template>
            <el-table-column
              prop="datasetName"
              label="数据集"
              min-width="180"
              show-overflow-tooltip
            />
            <el-table-column
              prop="fieldName"
              label="物理字段"
              min-width="150"
            />
            <el-table-column
              prop="typeName"
              label="实体类型"
              min-width="140"
            />
            <el-table-column
              label="启用状态"
              width="100"
              align="center"
            >
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="row.enabled === 1 ? 'success' : 'info'"
                  effect="plain"
                >
                  {{ row.enabled === 1 ? '已启用' : '已停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="updateTime"
              label="更新时间"
              width="170"
            />
            <el-table-column
              label="操作"
              width="110"
              align="center"
            >
              <template #default="{ row }">
                <el-button
                  link
                  type="danger"
                  size="small"
                  @click="handleDeleteBinding(row)"
                >
                  解绑
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 实体类型管理弹窗 -->
    <el-dialog
      v-model="typeDialogVisible"
      title="实体类型管理"
      width="680px"
    >
      <div class="dialog-subbar">
        <el-button
          type="primary"
          size="small"
          @click="startCreateType"
        >
          新增类型
        </el-button>
      </div>
      <el-table
        :data="entityTypes"
        size="small"
        style="margin-bottom: 16px"
      >
        <el-table-column
          prop="code"
          label="编码"
          width="130"
        />
        <el-table-column
          prop="name"
          label="名称"
          width="140"
        />
        <el-table-column
          prop="description"
          label="说明"
          show-overflow-tooltip
        />
        <el-table-column
          label="操作"
          width="120"
          align="center"
        >
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              @click="editType(row)"
            >
              编辑
            </el-button>
            <el-button
              link
              type="danger"
              size="small"
              @click="handleDeleteType(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-form
        :model="typeForm"
        label-width="96px"
        size="small"
      >
        <el-form-item label="类型编码">
          <el-input
            v-model="typeForm.code"
            :disabled="!!typeForm.id"
            placeholder="如 org / person / project"
          />
        </el-form-item>
        <el-form-item label="类型名称">
          <el-input
            v-model="typeForm.name"
            placeholder="如 单位 / 人员 / 项目"
          />
        </el-form-item>
        <el-form-item label="停用后缀">
          <el-input
            v-model="typeForm.suffixesText"
            placeholder="逗号分隔，如 有限公司,公司,集团"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input
            v-model="typeForm.description"
            type="textarea"
            :rows="2"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDialogVisible = false">
          关闭
        </el-button>
        <el-button
          type="primary"
          :loading="savingType"
          @click="submitTypeForm"
        >
          {{ typeForm.id ? '保存修改' : '创建类型' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 标准实体新增/编辑弹窗 -->
    <el-dialog
      v-model="entityDialogVisible"
      :title="entityForm.id ? '编辑标准实体' : '新建标准实体'"
      width="460px"
    >
      <el-form
        :model="entityForm"
        label-width="88px"
        size="small"
      >
        <el-form-item label="标准名称">
          <el-input
            v-model="entityForm.canonicalName"
            placeholder="请输入唯一标准实体名"
          />
        </el-form-item>
        <el-form-item label="实体编码">
          <el-input
            v-model="entityForm.code"
            placeholder="可选，业务编码"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="entityDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="savingEntity"
          @click="submitEntityForm"
        >
          确定
        </el-button>
      </template>
    </el-dialog>

    <!-- 合并实体弹窗 -->
    <el-dialog
      v-model="mergeDialogVisible"
      title="合并标准实体"
      width="460px"
    >
      <el-form
        label-width="96px"
        size="small"
      >
        <el-form-item label="被合并实体">
          <el-input
            :model-value="mergeForm.sourceName"
            disabled
          />
        </el-form-item>
        <el-form-item label="合并至目标">
          <el-select
            v-model="mergeForm.targetId"
            filterable
            placeholder="选择保留的目标实体"
            style="width: 100%"
          >
            <el-option
              v-for="item in entities.filter(e => e.id !== mergeForm.sourceId)"
              :key="item.id"
              :label="item.canonicalName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="mergeDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="submittingMerge"
          @click="submitMerge"
        >
          确认合并
        </el-button>
      </template>
    </el-dialog>

    <!-- 拆分实体弹窗 -->
    <el-dialog
      v-model="splitDialogVisible"
      title="拆分标准实体"
      width="520px"
    >
      <el-form
        label-width="104px"
        size="small"
      >
        <el-form-item label="源实体">
          <el-input
            :model-value="splitForm.sourceName"
            disabled
          />
        </el-form-item>
        <el-form-item label="新实体标准名">
          <el-input
            v-model="splitForm.newCanonicalName"
            placeholder="请输入拆分出的新实体名"
          />
        </el-form-item>
        <el-form-item label="迁移别名">
          <el-checkbox-group v-model="splitForm.aliasIds">
            <el-checkbox
              v-for="al in splitCandidateAliases"
              :key="al.id"
              :value="al.id"
            >
              {{ al.aliasText }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="splitDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="submittingSplit"
          @click="submitSplit"
        >
          确认拆分
        </el-button>
      </template>
    </el-dialog>

    <!-- 手动添加别名弹窗 -->
    <el-dialog
      v-model="aliasDialogVisible"
      title="添加确认别名"
      width="440px"
    >
      <el-form
        label-width="88px"
        size="small"
      >
        <el-form-item label="目标实体">
          <el-input
            :model-value="selectedEntityName"
            disabled
          />
        </el-form-item>
        <el-form-item label="原始别名">
          <el-input
            v-model="aliasForm.aliasText"
            placeholder="库里真实出现的原始字符串"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="aliasDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="savingAlias"
          @click="submitManualAlias"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- 候选改挂实体弹窗 -->
    <el-dialog
      v-model="reassignDialogVisible"
      title="候选别名改挂实体"
      width="460px"
    >
      <el-form
        label-width="88px"
        size="small"
      >
        <el-form-item label="候选别名">
          <el-input
            :model-value="reassignForm.aliasText"
            disabled
          />
        </el-form-item>
        <el-form-item label="目标实体">
          <el-select
            v-model="reassignForm.targetEntityId"
            filterable
            placeholder="选择已有标准实体"
            style="width: 100%"
          >
            <el-option
              v-for="item in entities"
              :key="item.id"
              :label="item.canonicalName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reassignDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="submittingReassign"
          @click="submitReassign"
        >
          确认改挂
        </el-button>
      </template>
    </el-dialog>

    <!-- 新增字段绑定弹窗 -->
    <el-dialog
      v-model="bindingDialogVisible"
      title="新增字段绑定"
      width="480px"
    >
      <el-form
        label-width="88px"
        size="small"
      >
        <el-form-item label="数据集">
          <el-select
            v-model="bindingForm.datasetId"
            filterable
            placeholder="选择数据集"
            style="width: 100%"
            @change="handleBindingDatasetChange"
          >
            <el-option
              v-for="ds in datasets"
              :key="ds.id"
              :label="ds.name"
              :value="ds.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="物理字段">
          <el-select
            v-model="bindingForm.fieldName"
            filterable
            placeholder="仅列出物理字段 (extField=0)"
            style="width: 100%"
          >
            <el-option
              v-for="f in bindingFields"
              :key="f.originName || f.name"
              :label="`${f.originName || f.name}${f.name && f.originName && f.name !== f.originName ? ` (${f.name})` : ''}`"
              :value="f.originName || f.name"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="实体类型">
          <el-select
            v-model="bindingForm.typeId"
            placeholder="选择实体类型"
            style="width: 100%"
          >
            <el-option
              v-for="item in entityTypes"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bindingDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="savingBinding"
          @click="submitBinding"
        >
          保存绑定
        </el-button>
      </template>
    </el-dialog>

    <!-- 审计日志抽屉 -->
    <el-drawer
      v-model="changelogVisible"
      title="实体对齐变更审计日志"
      size="560px"
    >
      <el-table
        v-loading="loadingChangelog"
        :data="changelogs"
        size="small"
      >
        <template #empty>
          <el-empty
            description="暂无审计记录"
            :image-size="60"
          />
        </template>
        <el-table-column
          prop="createTime"
          label="时间"
          width="160"
        />
        <el-table-column
          prop="action"
          label="动作"
          width="100"
        />
        <el-table-column
          prop="targetType"
          label="对象"
          width="100"
        />
        <el-table-column
          prop="operator"
          label="操作人"
          width="100"
        />
        <el-table-column
          label="详情"
          min-width="140"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span>{{ row.afterJson || row.beforeJson || '-' }}</span>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import echarts from '@web/shared/src/utils/echarts';
import { notifyError, notifySuccess, notifyWarning } from '@web/shared';
import { getDatasetFields, getDatasetPage } from '@web/shared/src/api/warehouse';
import {
  confirmEntityAlias,
  deleteEntity,
  deleteEntityBinding,
  deleteEntityType,
  getEntityDetail,
  getEntityGraph,
  getEntityScanStatus,
  listEntities,
  listEntityAliases,
  listEntityBindings,
  listEntityChangelog,
  listEntityTypes,
  mergeEntities,
  reassignEntityAlias,
  rejectEntityAlias,
  saveEntity,
  saveEntityAlias,
  saveEntityBinding,
  saveEntityType,
  scanEntityValues,
  splitEntity,
  suggestEntityAliases,
  updateEntity,
  updateEntityType
} from '@web/shared/src/api/entity';

const activeTab = ref('graph');
const keyword = ref('');
const entityTypes = ref([]);
const selectedTypeId = ref(null);

const entities = ref([]);
const entityTotal = ref(0);
const loadingEntities = ref(false);
const selectedEntityId = ref(null);

const candidates = ref([]);
const candidateTotal = ref(0);
const loadingCandidates = ref(false);

const bindings = ref([]);
const loadingBindings = ref(false);

const loadingGraph = ref(false);
const graphRef = ref(null);
const graphNodesCount = ref(0);
let graphChart = null;
let graphResizeObserver = null;

// 扫描与推荐状态
const scanPolling = ref(false);
const scanStatus = ref(null);
let scanTimer = null;
const suggestLoading = ref('');

// 各类弹窗状态
const typeDialogVisible = ref(false);
const savingType = ref(false);
const typeForm = reactive({ id: null, code: '', name: '', suffixesText: '有限公司,公司,集团', description: '' });

const entityDialogVisible = ref(false);
const savingEntity = ref(false);
const entityForm = reactive({ id: null, canonicalName: '', code: '' });

const mergeDialogVisible = ref(false);
const submittingMerge = ref(false);
const mergeForm = reactive({ sourceId: null, sourceName: '', targetId: null });

const splitDialogVisible = ref(false);
const submittingSplit = ref(false);
const splitCandidateAliases = ref([]);
const splitForm = reactive({ sourceId: null, sourceName: '', newCanonicalName: '', aliasIds: [] });

const aliasDialogVisible = ref(false);
const savingAlias = ref(false);
const aliasForm = reactive({ aliasText: '' });

const reassignDialogVisible = ref(false);
const submittingReassign = ref(false);
const reassignForm = reactive({ id: null, aliasText: '', targetEntityId: null });

const bindingDialogVisible = ref(false);
const savingBinding = ref(false);
const datasets = ref([]);
const bindingFields = ref([]);
const bindingForm = reactive({ datasetId: null, fieldName: '', typeId: null });

const changelogVisible = ref(false);
const loadingChangelog = ref(false);
const changelogs = ref([]);

const selectedEntityName = computed(() => {
  const found = entities.value.find(e => e.id === selectedEntityId.value);
  return found ? found.canonicalName : '';
});

const scanProgressText = computed(() => {
  if (!scanPolling.value) return '扫描原始值';
  if (!scanStatus.value) return '扫描中...';
  const { scannedBindings = 0, bindingCount = 0 } = scanStatus.value;
  return `扫描中 (${scannedBindings}/${bindingCount})`;
});

const formatConfidence = val => {
  if (val == null) return '-';
  const num = Number(val);
  return Number.isFinite(num) ? `${Math.round(num * 100)}%` : '-';
};

const loadTypes = async () => {
  try {
    const res = await listEntityTypes({});
    entityTypes.value = res.data || [];
    if (!selectedTypeId.value && entityTypes.value.length > 0) {
      selectedTypeId.value = entityTypes.value[0].id;
    } else if (
      selectedTypeId.value &&
      !entityTypes.value.some(t => t.id === selectedTypeId.value)
    ) {
      selectedTypeId.value = entityTypes.value[0]?.id || null;
    }
  } catch {
    notifyError('加载实体类型失败');
  }
};

const loadEntities = async () => {
  if (!selectedTypeId.value) {
    entities.value = [];
    entityTotal.value = 0;
    return;
  }
  loadingEntities.value = true;
  try {
    const res = await listEntities({
      typeId: selectedTypeId.value,
      status: 'ACTIVE',
      keyword: keyword.value || undefined,
      pageNum: 1,
      pageSize: 100
    });
    const page = res.data || {};
    entities.value = page.records || [];
    entityTotal.value = page.total || entities.value.length;
  } catch {
    notifyError('加载标准实体失败');
  } finally {
    loadingEntities.value = false;
  }
};

const loadCandidates = async () => {
  if (!selectedTypeId.value) {
    candidates.value = [];
    candidateTotal.value = 0;
    return;
  }
  loadingCandidates.value = true;
  try {
    const res = await listEntityAliases({
      typeId: selectedTypeId.value,
      status: 'CANDIDATE',
      keyword: keyword.value || undefined,
      pageNum: 1,
      pageSize: 100
    });
    const page = res.data || {};
    candidates.value = (page.records || []).slice().sort((a, b) => (b.confidence || 0) - (a.confidence || 0));
    candidateTotal.value = page.total || candidates.value.length;
  } catch {
    notifyError('加载待确认候选失败');
  } finally {
    loadingCandidates.value = false;
  }
};

const renderGraph = data => {
  const nodes = data?.nodes || [];
  const edges = data?.edges || [];
  graphNodesCount.value = nodes.length;
  if (!graphRef.value) return;
  if (!graphChart) {
    graphChart = echarts.init(graphRef.value);
  }
  if (!nodes.length) {
    graphChart.clear();
    return;
  }

  const categoryIndex = { ENTITY: 0, ALIAS: 1, OCCURRENCE: 2 };
  const mappedNodes = nodes.map(n => {
    const isCandidate = n.category === 'ALIAS' && n.meta?.status === 'CANDIDATE';
    return {
      id: n.id,
      name: n.label,
      category: categoryIndex[n.category] ?? 1,
      symbolSize: n.category === 'ENTITY' ? 38 : n.category === 'ALIAS' ? 24 : 18,
      itemStyle: isCandidate
        ? { color: '#FFFFFF', borderColor: '#D97706', borderWidth: 2, borderType: 'dashed' }
        : undefined,
      value: n.meta
    };
  });

  const mappedLinks = edges.map(e => ({
    source: e.source,
    target: e.target,
    lineStyle: {
      type: e.dashed ? 'dashed' : 'solid',
      width: e.dashed ? 1.2 : 1.8,
      color: e.dashed ? '#D97706' : '#94A3B8',
      curveness: 0.08
    }
  }));

  graphChart.setOption({
    tooltip: {
      trigger: 'item',
      formatter: params => {
        if (params.dataType === 'node') {
          const meta = params.data?.value || {};
          if (meta.rowCount != null) {
            return `${params.data.name}<br/>行数：${meta.rowCount}`;
          }
          if (meta.status) {
            return `${params.data.name}<br/>状态：${meta.status}${meta.source ? ` · 来源：${meta.source}` : ''}`;
          }
          return params.data.name;
        }
        return '';
      }
    },
    series: [
      {
        type: 'graph',
        layout: 'force',
        roam: true,
        draggable: true,
        label: {
          show: true,
          position: 'right',
          fontSize: 12,
          color: '#1F2937'
        },
        categories: [
          { name: '标准实体', itemStyle: { color: '#2563EB' } },
          { name: '别名', itemStyle: { color: '#0F766E' } },
          { name: '出现位置', itemStyle: { color: '#64748B' } }
        ],
        force: {
          repulsion: 220,
          edgeLength: [70, 120]
        },
        edgeSymbol: ['none', 'arrow'],
        edgeSymbolSize: [4, 7],
        data: mappedNodes,
        links: mappedLinks
      }
    ]
  });
};

const loadGraph = async () => {
  if (!selectedTypeId.value) {
    renderGraph({ nodes: [], edges: [] });
    return;
  }
  loadingGraph.value = true;
  try {
    const res = await getEntityGraph({
      typeId: selectedTypeId.value,
      entityId: selectedEntityId.value || undefined,
      keyword: keyword.value || undefined
    });
    await nextTick();
    renderGraph(res.data || { nodes: [], edges: [] });
  } catch {
    notifyError('加载数据图谱失败');
  } finally {
    loadingGraph.value = false;
  }
};

const loadBindings = async () => {
  loadingBindings.value = true;
  try {
    const res = await listEntityBindings({
      typeId: selectedTypeId.value || undefined
    });
    bindings.value = res.data || [];
  } catch {
    notifyError('加载字段绑定失败');
  } finally {
    loadingBindings.value = false;
  }
};

const refreshWorkspace = async () => {
  await Promise.all([loadEntities(), loadCandidates(), loadGraph()]);
  if (activeTab.value === 'bindings') {
    await loadBindings();
  }
};

const handleTypeChange = () => {
  selectedEntityId.value = null;
  refreshWorkspace();
};

const handleTabChange = tab => {
  if (tab === 'bindings') {
    loadBindings();
  } else {
    nextTick(() => {
      graphChart?.resize();
      loadGraph();
    });
  }
};

const selectEntity = item => {
  selectedEntityId.value = item.id;
  loadGraph();
};

const clearSelectedEntity = () => {
  selectedEntityId.value = null;
  loadGraph();
};

// ── 扫描与推荐 ────────────────────────────────────────

const stopScanPolling = () => {
  if (scanTimer) {
    clearInterval(scanTimer);
    scanTimer = null;
  }
  scanPolling.value = false;
};

const handleScan = async () => {
  if (!selectedTypeId.value) return;
  try {
    const res = await scanEntityValues({ typeId: selectedTypeId.value });
    const status = res.data;
    scanStatus.value = status;
    if (!status?.taskId) {
      notifyWarning('未启动扫描任务');
      return;
    }
    scanPolling.value = true;
    scanTimer = setInterval(async () => {
      try {
        const pollRes = await getEntityScanStatus(status.taskId);
        scanStatus.value = pollRes.data;
        const st = pollRes.data?.status;
        if (st === 'SUCCESS') {
          stopScanPolling();
          notifySuccess(`扫描完成，共发现 ${pollRes.data?.totalValues || 0} 个原始值`);
          refreshWorkspace();
        } else if (st === 'FAILED') {
          stopScanPolling();
          notifyError(pollRes.data?.errorMessage || '扫描失败');
        }
      } catch {
        stopScanPolling();
      }
    }, 1500);
  } catch {
    notifyError('启动扫描失败');
  }
};

const handleSuggest = async useAi => {
  if (!selectedTypeId.value) return;
  suggestLoading.value = useAi ? 'ai' : 'rule';
  try {
    const res = await suggestEntityAliases({ typeId: selectedTypeId.value, useAi });
    const r = res.data || {};
    notifySuccess(
      `推荐完成：规则候选 ${r.ruleCandidates || 0} 条，AI 候选 ${r.aiCandidates || 0} 条`
    );
    await Promise.all([loadCandidates(), loadGraph()]);
  } catch {
    notifyError(useAi ? 'AI 推荐失败' : '规则推荐失败');
  } finally {
    suggestLoading.value = '';
  }
};

// ── 实体类型 CRUD ────────────────────────────────────

const openTypeManager = () => {
  startCreateType();
  typeDialogVisible.value = true;
};

const startCreateType = () => {
  typeForm.id = null;
  typeForm.code = '';
  typeForm.name = '';
  typeForm.suffixesText = '有限公司,公司,集团';
  typeForm.description = '';
};

const editType = row => {
  typeForm.id = row.id;
  typeForm.code = row.code;
  typeForm.name = row.name;
  typeForm.description = row.description || '';
  try {
    const rule = row.normalizeRule ? JSON.parse(row.normalizeRule) : {};
    typeForm.suffixesText = Array.isArray(rule.stripSuffixes) ? rule.stripSuffixes.join(',') : '';
  } catch {
    typeForm.suffixesText = '';
  }
};

const submitTypeForm = async () => {
  if (!typeForm.code.trim() || !typeForm.name.trim()) {
    return notifyWarning('请填写类型编码与名称');
  }
  savingType.value = true;
  try {
    const suffixes = typeForm.suffixesText
      .split(/[,，]/)
      .map(s => s.trim())
      .filter(Boolean);
    const payload = {
      id: typeForm.id || undefined,
      code: typeForm.code.trim(),
      name: typeForm.name.trim(),
      description: typeForm.description || undefined,
      normalizeRule: {
        trim: true,
        fullwidthToHalfwidth: true,
        lowercase: true,
        stripBrackets: true,
        stripSuffixes: suffixes
      }
    };
    if (typeForm.id) {
      await updateEntityType(payload);
      notifySuccess('实体类型已更新');
    } else {
      const res = await saveEntityType(payload);
      selectedTypeId.value = res.data?.id || selectedTypeId.value;
      notifySuccess('实体类型已创建');
    }
    await loadTypes();
    await refreshWorkspace();
    startCreateType();
  } catch {
    notifyError('保存实体类型失败');
  } finally {
    savingType.value = false;
  }
};

const handleDeleteType = async row => {
  try {
    await ElMessageBox.confirm(`确认删除实体类型「${row.name}」吗？`, '提示', { type: 'warning' });
    await deleteEntityType(row.id);
    notifySuccess('已删除实体类型');
    await loadTypes();
    await refreshWorkspace();
  } catch {
    // cancelled or handled
  }
};

// ── 标准实体 CRUD / 合并 / 拆分 ──────────────────────

const openEntityDialog = row => {
  entityForm.id = row?.id || null;
  entityForm.canonicalName = row?.canonicalName || '';
  entityForm.code = row?.code || '';
  entityDialogVisible.value = true;
};

const submitEntityForm = async () => {
  if (!entityForm.canonicalName.trim()) {
    return notifyWarning('请输入标准实体名称');
  }
  savingEntity.value = true;
  try {
    const payload = {
      id: entityForm.id || undefined,
      typeId: selectedTypeId.value,
      canonicalName: entityForm.canonicalName.trim(),
      code: entityForm.code.trim() || undefined
    };
    if (entityForm.id) {
      await updateEntity(payload);
      notifySuccess('标准实体已更新');
    } else {
      await saveEntity(payload);
      notifySuccess('标准实体已创建');
    }
    entityDialogVisible.value = false;
    await refreshWorkspace();
  } catch {
    notifyError('保存标准实体失败');
  } finally {
    savingEntity.value = false;
  }
};

const handleDeleteEntity = async row => {
  try {
    await ElMessageBox.confirm(`确认删除标准实体「${row.canonicalName}」吗？`, '提示', { type: 'warning' });
    await deleteEntity(row.id);
    if (selectedEntityId.value === row.id) selectedEntityId.value = null;
    notifySuccess('已删除标准实体');
    await refreshWorkspace();
  } catch {
    // cancelled
  }
};

const openMergeDialog = row => {
  mergeForm.sourceId = row.id;
  mergeForm.sourceName = row.canonicalName;
  mergeForm.targetId = null;
  mergeDialogVisible.value = true;
};

const submitMerge = async () => {
  if (!mergeForm.targetId) return notifyWarning('请选择合并目标实体');
  submittingMerge.value = true;
  try {
    await mergeEntities({ sourceId: mergeForm.sourceId, targetId: mergeForm.targetId });
    mergeDialogVisible.value = false;
    selectedEntityId.value = mergeForm.targetId;
    notifySuccess('实体合并成功');
    await refreshWorkspace();
  } catch {
    notifyError('实体合并失败');
  } finally {
    submittingMerge.value = false;
  }
};

const openSplitDialog = async row => {
  splitForm.sourceId = row.id;
  splitForm.sourceName = row.canonicalName;
  splitForm.newCanonicalName = '';
  splitForm.aliasIds = [];
  splitCandidateAliases.value = [];
  splitDialogVisible.value = true;
  try {
    const res = await getEntityDetail(row.id);
    splitCandidateAliases.value = (res.data?.aliases || []).filter(
      a => a.status === 'CONFIRMED' && a.source !== 'CANONICAL'
    );
  } catch {
    notifyError('加载实体别名失败');
  }
};

const submitSplit = async () => {
  if (!splitForm.newCanonicalName.trim() || !splitForm.aliasIds.length) {
    return notifyWarning('请填写新实体名称并勾选至少一条别名');
  }
  submittingSplit.value = true;
  try {
    await splitEntity({
      sourceId: splitForm.sourceId,
      newCanonicalName: splitForm.newCanonicalName.trim(),
      aliasIds: splitForm.aliasIds
    });
    splitDialogVisible.value = false;
    notifySuccess('实体拆分成功');
    await refreshWorkspace();
  } catch {
    notifyError('实体拆分失败');
  } finally {
    submittingSplit.value = false;
  }
};

// ── 别名与候选审批 ───────────────────────────────────

const openManualAliasDialog = () => {
  aliasForm.aliasText = '';
  aliasDialogVisible.value = true;
};

const submitManualAlias = async () => {
  if (!aliasForm.aliasText.trim() || !selectedEntityId.value) {
    return notifyWarning('请输入原始别名');
  }
  savingAlias.value = true;
  try {
    await saveEntityAlias({
      typeId: selectedTypeId.value,
      entityId: selectedEntityId.value,
      aliasText: aliasForm.aliasText.trim(),
      source: 'MANUAL',
      status: 'CONFIRMED'
    });
    aliasDialogVisible.value = false;
    notifySuccess('别名已添加并确认');
    await refreshWorkspace();
  } catch {
    notifyError('添加别名失败');
  } finally {
    savingAlias.value = false;
  }
};

const handleConfirmCandidate = async cand => {
  try {
    await confirmEntityAlias({
      id: cand.id,
      entityId: cand.entityId || undefined,
      canonicalName: cand.entityId ? undefined : cand.suggestedEntityName || cand.aliasText
    });
    notifySuccess('候选别名已确认生效');
    await refreshWorkspace();
  } catch {
    notifyError('确认候选失败');
  }
};

const openReassignDialog = cand => {
  reassignForm.id = cand.id;
  reassignForm.aliasText = cand.aliasText;
  reassignForm.targetEntityId = cand.entityId || null;
  reassignDialogVisible.value = true;
};

const submitReassign = async () => {
  if (!reassignForm.targetEntityId) return notifyWarning('请选择目标实体');
  submittingReassign.value = true;
  try {
    await reassignEntityAlias({
      id: reassignForm.id,
      targetEntityId: reassignForm.targetEntityId
    });
    reassignDialogVisible.value = false;
    notifySuccess('已改挂并确认归属');
    await refreshWorkspace();
  } catch {
    notifyError('改挂失败');
  } finally {
    submittingReassign.value = false;
  }
};

const handleRejectCandidate = async cand => {
  try {
    const { value } = await ElMessageBox.prompt('可选填写驳回原因（后续推荐将自动跳过该值）', '驳回候选', {
      confirmButtonText: '确认驳回',
      cancelButtonText: '取消',
      inputPlaceholder: '如：属于下属分公司，不应合并'
    });
    await rejectEntityAlias({ id: cand.id, reason: value || undefined });
    notifySuccess('已驳回候选');
    await Promise.all([loadCandidates(), loadGraph()]);
  } catch {
    // cancelled
  }
};

// ── 字段绑定 ─────────────────────────────────────────

const openBindingDialog = async () => {
  bindingForm.datasetId = null;
  bindingForm.fieldName = '';
  bindingForm.typeId = selectedTypeId.value;
  bindingFields.value = [];
  bindingDialogVisible.value = true;
  if (!datasets.value.length) {
    try {
      const res = await getDatasetPage({ pageNum: 1, pageSize: 200 });
      datasets.value = res.data?.records || res.data || [];
    } catch {
      notifyError('加载数据集列表失败');
    }
  }
};

const handleBindingDatasetChange = async datasetId => {
  bindingForm.fieldName = '';
  bindingFields.value = [];
  if (!datasetId) return;
  try {
    const res = await getDatasetFields(datasetId);
    bindingFields.value = (res.data || []).filter(f => Number(f.extField || 0) === 0);
  } catch {
    notifyError('加载数据集字段失败');
  }
};

const submitBinding = async () => {
  if (!bindingForm.datasetId || !bindingForm.fieldName || !bindingForm.typeId) {
    return notifyWarning('请选择数据集、物理字段与实体类型');
  }
  savingBinding.value = true;
  try {
    await saveEntityBinding({
      datasetId: bindingForm.datasetId,
      fieldName: bindingForm.fieldName,
      typeId: bindingForm.typeId,
      enabled: 1
    });
    bindingDialogVisible.value = false;
    notifySuccess('字段绑定已保存');
    await loadBindings();
  } catch {
    notifyError('保存字段绑定失败');
  } finally {
    savingBinding.value = false;
  }
};

const handleDeleteBinding = async row => {
  try {
    await ElMessageBox.confirm(`确认解绑「${row.datasetName || row.datasetId}.${row.fieldName}」吗？`, '提示', {
      type: 'warning'
    });
    await deleteEntityBinding(row.id);
    notifySuccess('已解绑字段');
    await loadBindings();
  } catch {
    // cancelled
  }
};

// ── 审计日志 ─────────────────────────────────────────

const openChangelog = async () => {
  changelogVisible.value = true;
  loadingChangelog.value = true;
  try {
    const res = await listEntityChangelog({ limit: 100 });
    changelogs.value = res.data || [];
  } catch {
    notifyError('加载审计日志失败');
  } finally {
    loadingChangelog.value = false;
  }
};

onMounted(async () => {
  await loadTypes();
  await refreshWorkspace();
  if (graphRef.value && typeof ResizeObserver !== 'undefined') {
    graphResizeObserver = new ResizeObserver(() => {
      graphChart?.resize();
    });
    graphResizeObserver.observe(graphRef.value);
  }
});

onBeforeUnmount(() => {
  stopScanPolling();
  graphResizeObserver?.disconnect();
  graphResizeObserver = null;
  if (graphChart) {
    graphChart.dispose();
    graphChart = null;
  }
});
</script>

<style scoped>
.entity-graph-page {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.entity-shell-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  background: var(--ai-bg-card, #ffffff);
  border-radius: var(--ai-radius-md, 10px);
}

.entity-topbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--ai-border, #e5e7eb);
}

.topbar-left,
.topbar-right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.cache-hint-tag {
  border-radius: 999px;
}

.entity-tabs {
  margin-top: 8px;
}

.three-col-layout {
  display: grid;
  grid-template-columns: 280px 1fr 310px;
  gap: 14px;
  min-height: 580px;
}

.panel-col {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--ai-border, #e5e7eb);
  border-radius: var(--ai-radius-md, 8px);
  background: #ffffff;
  overflow: hidden;
}

.col-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-bottom: 1px solid var(--ai-border, #e5e7eb);
  background: var(--ai-bg-subtle, #f9fafb);
}

.col-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary, #111827);
}

.sub-hint {
  font-weight: 400;
  color: var(--ai-text-secondary, #6b7280);
}

.entity-list-scroll,
.candidate-list-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
  max-height: 540px;
}

.entity-row {
  padding: 10px;
  border: 1px solid transparent;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.entity-row + .entity-row {
  margin-top: 6px;
}

.entity-row:hover {
  background: #f9fafb;
}

.entity-row.active {
  background: #eff6ff;
  border-color: #bfdbfe;
}

.entity-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--ai-text-primary, #111827);
  word-break: break-all;
}

.entity-meta {
  display: flex;
  gap: 10px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--ai-text-secondary, #6b7280);
}

.entity-row-ops {
  margin-top: 6px;
  display: flex;
  gap: 4px;
}

.graph-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  padding: 8px 12px;
  font-size: 12px;
  color: var(--ai-text-secondary, #6b7280);
  border-bottom: 1px solid var(--ai-border, #f3f4f6);
}

.dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 5px;
  vertical-align: middle;
}

.dot-entity {
  background: #2563eb;
}

.dot-alias {
  background: #0f766e;
}

.dot-candidate {
  background: #ffffff;
  border: 1.5px dashed #d97706;
}

.dot-occ {
  background: #64748b;
}

.graph-canvas-wrap {
  position: relative;
  flex: 1;
  min-height: 500px;
}

.graph-canvas {
  width: 100%;
  height: 500px;
}

.graph-empty-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.candidate-card {
  padding: 10px;
  border: 1px solid var(--ai-border, #e5e7eb);
  border-radius: 6px;
  background: #ffffff;
}

.candidate-card + .candidate-card {
  margin-top: 8px;
}

.cand-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.cand-alias {
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary, #111827);
  word-break: break-all;
}

.cand-target {
  margin-top: 6px;
  font-size: 12px;
  color: var(--ai-text-secondary, #4b5563);
}

.cand-reason {
  margin-top: 4px;
  font-size: 12px;
  color: var(--ai-text-secondary, #6b7280);
}

.cand-actions {
  margin-top: 8px;
  display: flex;
  gap: 6px;
}

.binding-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.binding-tip {
  font-size: 12px;
  color: var(--ai-text-secondary, #6b7280);
}

.dialog-subbar {
  margin-bottom: 10px;
  display: flex;
  justify-content: flex-end;
}

@media (max-width: 1200px) {
  .three-col-layout {
    grid-template-columns: 1fr;
  }
}
</style>
