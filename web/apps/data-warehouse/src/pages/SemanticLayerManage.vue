<template>
  <AiPageShell class="semantic-layer-page">
    <div class="semantic-header-bar">
      <el-tabs
        v-model="activeTab"
        class="semantic-tabs"
      >
        <el-tab-pane
          label="语义模型"
          name="models"
        />
        <el-tab-pane
          label="语义维度"
          name="dimensions"
        />
        <el-tab-pane
          label="语义指标"
          name="metrics"
        />
        <el-tab-pane
          label="模型关联图"
          name="relations"
        />
      </el-tabs>
      <div class="semantic-header-actions">
        <el-button
          :loading="syncReplaying"
          @click="handleReplaySync"
        >
          补偿同步索引
        </el-button>
      </div>
    </div>

    <!-- 1. 语义模型 -->
    <template v-if="activeTab === 'models'">
      <AiFilterBar :model="modelQuery">
        <el-form-item label="关键字">
          <el-input
            v-model="modelQuery.keyword"
            placeholder="编码 / 名称"
            clearable
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="审批状态">
          <el-select
            v-model="modelQuery.approvalStatus"
            clearable
            placeholder="全部"
            style="width: 160px"
          >
            <el-option
              v-for="s in APPROVAL_OPTIONS"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
        </el-form-item>
        <template #actions>
          <el-button @click="openInitDatasetDialog">
            从 Dataset 一键初始化
          </el-button>
          <el-button
            class="ai-btn-primary"
            @click="openModelDrawer()"
          >
            新建模型
          </el-button>
        </template>
      </AiFilterBar>

      <AiProTable
        v-model:page-num="modelPage.pageNum"
        v-model:page-size="modelPage.pageSize"
        :data="pagedModels"
        :loading="loading"
        :first-loading="firstLoading"
        :total="models.length"
        :row-actions="getModelRowActions"
        empty-text="暂无语义模型，可通过「从 Dataset 一键初始化」快速生成草稿"
        @retry="loadModels"
      >
        <el-table-column
          prop="code"
          label="模型编码"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          prop="name"
          label="模型名称"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          label="关联数据集"
          min-width="160"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ datasetNameById(row.datasetId) }}
          </template>
        </el-table-column>
        <el-table-column
          prop="ontologyObjectCode"
          label="Ontology 对象"
          min-width="140"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ row.ontologyObjectCode || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="primaryKeyCol"
          label="主键列"
          width="120"
          show-overflow-tooltip
        />
        <el-table-column
          label="审批状态"
          width="120"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              :type="statusTagType(row.approvalStatus)"
              size="small"
            >
              {{ statusLabel(row.approvalStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="version"
          label="版本"
          width="80"
          align="center"
        />
      </AiProTable>
    </template>

    <!-- 2. 语义维度 -->
    <template v-else-if="activeTab === 'dimensions'">
      <AiFilterBar :model="dimQuery">
        <el-form-item label="所属模型">
          <el-select
            v-model="dimQuery.modelId"
            clearable
            placeholder="全部模型"
            style="width: 220px"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="dimQuery.keyword"
            placeholder="编码 / 名称"
            clearable
            style="width: 200px"
          />
        </el-form-item>
        <template #actions>
          <el-button
            class="ai-btn-primary"
            @click="openDimDrawer()"
          >
            新建维度
          </el-button>
        </template>
      </AiFilterBar>

      <AiProTable
        v-model:page-num="dimPage.pageNum"
        v-model:page-size="dimPage.pageSize"
        :data="pagedDimensions"
        :loading="loading"
        :first-loading="firstLoading"
        :total="dimensions.length"
        :row-actions="getDimRowActions"
        empty-text="暂无语义维度"
        @retry="loadDimensions"
      >
        <el-table-column
          label="所属模型"
          min-width="150"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ modelNameById(row.modelId) }}
          </template>
        </el-table-column>
        <el-table-column
          prop="code"
          label="维度编码"
          min-width="140"
          show-overflow-tooltip
        />
        <el-table-column
          prop="name"
          label="维度名称"
          min-width="140"
          show-overflow-tooltip
        />
        <el-table-column
          prop="dimType"
          label="类型"
          width="120"
        />
        <el-table-column
          prop="expr"
          label="物理表达式"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          label="公共维度"
          width="120"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              v-if="row.isCommon === 1"
              type="success"
              size="small"
            >
              {{ row.conformedKey || '是' }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column
          prop="rlsPolicyKey"
          label="RLS 策略"
          min-width="150"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ row.rlsPolicyKey || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="ontologyObjectCode"
          label="本体对象"
          min-width="130"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ row.ontologyObjectCode || '-' }}
          </template>
        </el-table-column>
      </AiProTable>
    </template>

    <!-- 3. 语义指标 -->
    <template v-else-if="activeTab === 'metrics'">
      <AiFilterBar :model="metricQuery">
        <el-form-item label="所属模型">
          <el-select
            v-model="metricQuery.modelId"
            clearable
            placeholder="全部模型"
            style="width: 220px"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="metricQuery.keyword"
            placeholder="编码 / 名称"
            clearable
            style="width: 200px"
          />
        </el-form-item>
        <el-form-item label="审批状态">
          <el-select
            v-model="metricQuery.approvalStatus"
            clearable
            placeholder="全部"
            style="width: 150px"
          >
            <el-option
              v-for="s in APPROVAL_OPTIONS"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
        </el-form-item>
        <template #actions>
          <el-button
            class="ai-btn-primary"
            @click="openMetricDrawer()"
          >
            新建指标
          </el-button>
        </template>
      </AiFilterBar>

      <AiProTable
        v-model:page-num="metricPage.pageNum"
        v-model:page-size="metricPage.pageSize"
        :data="pagedMetrics"
        :loading="loading"
        :first-loading="firstLoading"
        :total="metrics.length"
        :row-actions="getMetricRowActions"
        empty-text="暂无语义指标"
        @retry="loadMetrics"
      >
        <el-table-column
          label="所属模型"
          min-width="150"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ modelNameById(row.modelId) }}
          </template>
        </el-table-column>
        <el-table-column
          prop="code"
          label="指标编码"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          prop="name"
          label="指标名称"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          prop="metricType"
          label="类型"
          width="100"
        />
        <el-table-column
          prop="aggType"
          label="聚合"
          width="110"
        >
          <template #default="{ row }">
            {{ row.aggType || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="aggExpr"
          label="口径公式 / 列"
          min-width="180"
          show-overflow-tooltip
        />
        <el-table-column
          prop="unit"
          label="单位"
          width="80"
          align="center"
        >
          <template #default="{ row }">
            {{ row.unit || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          label="审批状态"
          width="110"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              :type="statusTagType(row.approvalStatus)"
              size="small"
            >
              {{ statusLabel(row.approvalStatus) }}
            </el-tag>
          </template>
        </el-table-column>
      </AiProTable>
    </template>

    <!-- 4. 模型关联图 -->
    <template v-else>
      <AiFilterBar :model="relQuery">
        <el-form-item label="状态">
          <el-select
            v-model="relQuery.status"
            clearable
            placeholder="全部"
            style="width: 150px"
          >
            <el-option
              label="已启用 (ACTIVE)"
              value="ACTIVE"
            />
            <el-option
              label="已禁用 (DISABLED)"
              value="DISABLED"
            />
          </el-select>
        </el-form-item>
        <template #actions>
          <el-button
            :loading="importingOntology"
            @click="handleImportOntology"
          >
            从 Ontology 导入关系草稿
          </el-button>
          <el-button
            class="ai-btn-primary"
            @click="openRelDrawer()"
          >
            新建关联
          </el-button>
        </template>
      </AiFilterBar>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="relation-tip"
        title="从 Ontology 导入的关系默认处于 DISABLED 状态：启用前必须核对并补全合法的基数（cardinality）与关联键映射（joinKeysJson）。"
      />

      <AiProTable
        v-model:page-num="relPage.pageNum"
        v-model:page-size="relPage.pageSize"
        :data="pagedRelations"
        :loading="loading"
        :first-loading="firstLoading"
        :total="relations.length"
        :row-actions="getRelRowActions"
        empty-text="暂无模型关联关系"
        @retry="loadRelations"
      >
        <el-table-column
          prop="code"
          label="关系编码"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          label="左模型 -> 右模型"
          min-width="200"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ modelNameById(row.leftModelId) }} → {{ modelNameById(row.rightModelId) }}
          </template>
        </el-table-column>
        <el-table-column
          prop="cardinality"
          label="基数"
          width="90"
          align="center"
        >
          <template #default="{ row }">
            {{ row.cardinality || '待补全' }}
          </template>
        </el-table-column>
        <el-table-column
          prop="sourceType"
          label="来源"
          width="130"
          align="center"
        />
        <el-table-column
          prop="joinKeysJson"
          label="关联键 JSON"
          min-width="200"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ row.joinKeysJson || '待补全' }}
          </template>
        </el-table-column>
        <el-table-column
          label="审批状态"
          width="110"
          align="center"
        >
          <template #default="{ row }">
            <el-tag
              :type="row.status === 'ACTIVE' ? 'success' : 'info'"
              size="small"
            >
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
      </AiProTable>
    </template>

    <!-- 一键初始化弹窗 -->
    <AiFormDialog
      v-model="initDialogVisible"
      title="从 Dataset 一键初始化语义模型"
      :saving="submitting"
      width="520px"
      @submit="submitInitFromDataset"
    >
      <el-form label-width="110px">
        <el-form-item
          label="目标数据集"
          required
        >
          <el-select
            v-model="initForm.datasetId"
            filterable
            remote
            :remote-method="searchDatasets"
            :loading="datasetLoading"
            placeholder="请选择数据集（支持关键字检索）"
            style="width: 100%"
          >
            <el-option
              v-for="ds in datasets"
              :key="ds.id"
              :label="ds.name"
              :value="ds.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="模型编码">
          <el-input
            v-model="initForm.modelCode"
            placeholder="留空自动生成 sem_ds_<id>"
          />
        </el-form-item>
        <el-form-item label="模型名称">
          <el-input
            v-model="initForm.modelName"
            placeholder="留空沿用数据集名称"
          />
        </el-form-item>
        <el-form-item label="Ontology 对象">
          <el-input
            v-model="initForm.ontologyObjectCode"
            placeholder="可选，如 SysAuditLog"
          />
        </el-form-item>
      </el-form>
    </AiFormDialog>

    <!-- 模型编辑抽屉 -->
    <AiFormDrawer
      v-model="modelDrawerVisible"
      :title="modelForm.id ? '编辑语义模型' : '新建语义模型'"
      :saving="submitting"
      @submit="submitModel"
    >
      <el-form label-width="110px">
        <el-form-item
          label="模型编码"
          required
        >
          <el-input
            v-model="modelForm.code"
            placeholder="如 audit_log_model"
          />
        </el-form-item>
        <el-form-item
          label="模型名称"
          required
        >
          <el-input
            v-model="modelForm.name"
            placeholder="如 安全审计日志模型"
          />
        </el-form-item>
        <el-form-item
          label="绑定数据集"
          required
        >
          <el-select
            v-model="modelForm.datasetId"
            filterable
            remote
            :remote-method="searchDatasets"
            :loading="datasetLoading"
            placeholder="请选择数据集（支持关键字检索）"
            style="width: 100%"
          >
            <el-option
              v-for="ds in datasets"
              :key="ds.id"
              :label="ds.name"
              :value="ds.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="主键列名"
          required
        >
          <el-input
            v-model="modelForm.primaryKeyCol"
            placeholder="如 id"
          />
        </el-form-item>
        <el-form-item label="默认时间列">
          <el-input
            v-model="modelForm.defaultTimeCol"
            placeholder="如 stat_date"
          />
        </el-form-item>
        <el-form-item label="Ontology 对象">
          <el-input
            v-model="modelForm.ontologyObjectCode"
            placeholder="可选，如 SysAuditLog"
          />
        </el-form-item>
        <el-form-item label="默认过滤条件">
          <el-input
            v-model="modelForm.defaultFilterSql"
            placeholder="如 is_deleted = 0"
          />
        </el-form-item>
        <el-form-item label="业务描述">
          <el-input
            v-model="modelForm.description"
            type="textarea"
            :rows="2"
          />
        </el-form-item>
      </el-form>
    </AiFormDrawer>

    <!-- 维度编辑抽屉 -->
    <AiFormDrawer
      v-model="dimDrawerVisible"
      :title="dimForm.id ? '编辑语义维度' : '新建语义维度'"
      :saving="submitting"
      @submit="submitDim"
    >
      <el-form label-width="115px">
        <el-form-item
          label="所属模型"
          required
        >
          <el-select
            v-model="dimForm.modelId"
            placeholder="请选择模型"
            style="width: 100%"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="维度编码"
          required
        >
          <el-input
            v-model="dimForm.code"
            placeholder="如 dept_id"
          />
        </el-form-item>
        <el-form-item
          label="维度名称"
          required
        >
          <el-input
            v-model="dimForm.name"
            placeholder="如 所属部门"
          />
        </el-form-item>
        <el-form-item
          label="维度类型"
          required
        >
          <el-select
            v-model="dimForm.dimType"
            style="width: 100%"
          >
            <el-option
              v-for="t in ['TIME', 'CATEGORICAL', 'HIERARCHY', 'GEO', 'ENTITY_ID']"
              :key="t"
              :label="t"
              :value="t"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="物理表达式"
          required
        >
          <el-input
            v-model="dimForm.expr"
            placeholder="物理列名或 Doris 表达式"
          />
        </el-form-item>
        <el-form-item label="数据类型">
          <el-select
            v-model="dimForm.dataType"
            style="width: 100%"
          >
            <el-option
              v-for="t in ['STRING', 'DATE', 'DATETIME', 'BIGINT', 'INT']"
              :key="t"
              :label="t"
              :value="t"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="公共一致性维度">
          <el-switch
            v-model="dimForm.isCommon"
            :active-value="1"
            :inactive-value="0"
          />
        </el-form-item>
        <el-form-item
          v-if="dimForm.isCommon === 1"
          label="对齐键"
        >
          <el-input
            v-model="dimForm.conformedKey"
            placeholder="如 dept_id"
          />
        </el-form-item>
        <el-form-item label="RLS 策略键">
          <el-select
            v-model="dimForm.rlsPolicyKey"
            clearable
            placeholder="无"
            style="width: 100%"
          >
            <el-option
              label="CURRENT_USER_ID"
              value="CURRENT_USER_ID"
            />
            <el-option
              label="CURRENT_USER_DEPT"
              value="CURRENT_USER_DEPT"
            />
            <el-option
              label="CURRENT_DEPT_AND_CHILDREN"
              value="CURRENT_DEPT_AND_CHILDREN"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="Ontology 对象">
          <el-input
            v-model="dimForm.ontologyObjectCode"
            placeholder="可选，如 SysDepartment"
          />
        </el-form-item>
        <el-form-item label="枚举映射 JSON">
          <el-input
            v-model="dimForm.dictMappingJson"
            type="textarea"
            :rows="2"
            placeholder="{&quot;高风险&quot;:3}"
          />
        </el-form-item>
        <el-form-item label="同义词 JSON">
          <el-input
            v-model="dimForm.synonymsJson"
            placeholder="[&quot;部门&quot;,&quot;组织&quot;]"
          />
        </el-form-item>
      </el-form>
    </AiFormDrawer>

    <!-- 指标编辑抽屉 -->
    <AiFormDrawer
      v-model="metricDrawerVisible"
      :title="metricForm.id ? '编辑语义指标' : '新建语义指标'"
      :saving="submitting"
      @submit="submitMetric"
    >
      <el-form label-width="115px">
        <el-form-item
          label="指标编码"
          required
        >
          <el-input
            v-model="metricForm.code"
            placeholder="如 high_risk_audit_cnt"
          />
        </el-form-item>
        <el-form-item
          label="指标名称"
          required
        >
          <el-input
            v-model="metricForm.name"
            placeholder="如 高风险审计次数"
          />
        </el-form-item>
        <el-form-item
          label="指标类型"
          required
        >
          <el-select
            v-model="metricForm.metricType"
            style="width: 100%"
          >
            <el-option
              label="原子指标 (ATOMIC)"
              value="ATOMIC"
            />
            <el-option
              label="派生指标 (DERIVED)"
              value="DERIVED"
            />
            <el-option
              label="复合比率 (RATIO)"
              value="RATIO"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="所属模型">
          <el-select
            v-model="metricForm.modelId"
            clearable
            placeholder="RATIO 可留空"
            style="width: 100%"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="metricForm.metricType !== 'RATIO'"
          label="聚合方式"
        >
          <el-select
            v-model="metricForm.aggType"
            style="width: 100%"
          >
            <el-option
              v-for="a in ['SUM', 'COUNT', 'COUNT_DISTINCT', 'AVG', 'MAX', 'MIN']"
              :key="a"
              :label="a"
              :value="a"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="聚合列 / 公式"
          required
        >
          <el-input
            v-model="metricForm.aggExpr"
            placeholder="列名或 ${a} / ${b}"
          />
        </el-form-item>
        <el-form-item
          v-if="metricForm.metricType === 'DERIVED'"
          label="固化过滤条件"
        >
          <el-input
            v-model="metricForm.filterExpr"
            placeholder="如 risk_level = 3"
          />
        </el-form-item>
        <el-form-item
          v-if="metricForm.metricType === 'RATIO' || metricForm.metricType === 'DERIVED'"
          label="引用指标 JSON"
        >
          <el-input
            v-model="metricForm.refMetricCodesJson"
            placeholder="[&quot;high_risk_cnt&quot;,&quot;audit_total_cnt&quot;]（留空时后端将自动从公式 ${code} 解析）"
          />
        </el-form-item>
        <el-form-item label="默认时间维度">
          <el-input
            v-model="metricForm.timeDimCode"
            placeholder="可选，如 stat_date"
          />
        </el-form-item>
        <el-form-item label="允许维度 JSON">
          <el-input
            v-model="metricForm.allowedDimCodesJson"
            placeholder="[&quot;dept_id&quot;,&quot;stat_date&quot;]"
          />
        </el-form-item>
        <el-form-item label="下钻列 JSON">
          <el-input
            v-model="metricForm.drilldownColumnsJson"
            placeholder="[&quot;id&quot;,&quot;operator_name&quot;]"
          />
        </el-form-item>
        <el-form-item label="单位 / 精度">
          <div class="unit-precision-row">
            <el-input
              v-model="metricForm.unit"
              placeholder="次 / %"
              style="width: 120px"
            />
            <el-input-number
              v-model="metricForm.precisionScale"
              :min="0"
              :max="6"
            />
          </div>
        </el-form-item>
        <el-form-item label="口径说明">
          <el-input
            v-model="metricForm.formulaDesc"
            type="textarea"
            :rows="2"
          />
        </el-form-item>
        <el-form-item label="同义词 JSON">
          <el-input
            v-model="metricForm.synonymsJson"
            placeholder="[&quot;高危审计&quot;]"
          />
        </el-form-item>
      </el-form>
    </AiFormDrawer>

    <!-- 关联关系编辑抽屉 -->
    <AiFormDrawer
      v-model="relDrawerVisible"
      :title="relForm.id ? '编辑模型关联' : '新建模型关联'"
      :saving="submitting"
      @submit="submitRel"
    >
      <el-form label-width="110px">
        <el-form-item
          label="关系编码"
          required
        >
          <el-input
            v-model="relForm.code"
            placeholder="如 rel_order_refund"
          />
        </el-form-item>
        <el-form-item
          label="左模型"
          required
        >
          <el-select
            v-model="relForm.leftModelId"
            style="width: 100%"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="右模型"
          required
        >
          <el-select
            v-model="relForm.rightModelId"
            style="width: 100%"
          >
            <el-option
              v-for="m in allModels"
              :key="m.id"
              :label="`${m.name} (${m.code})`"
              :value="m.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="连接类型">
          <el-select
            v-model="relForm.joinType"
            style="width: 100%"
          >
            <el-option
              label="LEFT"
              value="LEFT"
            />
            <el-option
              label="INNER"
              value="INNER"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="基数">
          <el-select
            v-model="relForm.cardinality"
            clearable
            placeholder="启用前必填"
            style="width: 100%"
          >
            <el-option
              v-for="c in ['1:1', 'N:1', '1:N', 'N:M']"
              :key="c"
              :label="c"
              :value="c"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="关联键 JSON">
          <el-input
            v-model="relForm.joinKeysJson"
            type="textarea"
            :rows="2"
            placeholder="[{&quot;leftCol&quot;:&quot;dept_id&quot;,&quot;rightCol&quot;:&quot;id&quot;}]"
          />
        </el-form-item>
      </el-form>
    </AiFormDrawer>
  </AiPageShell>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted, onBeforeUnmount } from 'vue';
import { ElMessageBox } from 'element-plus';
import {
  AiPageShell,
  AiFilterBar,
  AiProTable,
  AiFormDrawer,
  AiFormDialog
} from '@web/shared';
import { notifySuccess, notifyWarning } from '@web/shared/utils/notify';
import {
  listDatasetsForSemantic,
  listSemModels,
  initSemModelFromDataset,
  createSemModel,
  updateSemModel,
  approveSemModel,
  deleteSemModel,
  listSemDimensions,
  createSemDimension,
  updateSemDimension,
  deleteSemDimension,
  listSemMetrics,
  createSemMetric,
  updateSemMetric,
  approveSemMetric,
  deleteSemMetric,
  listSemRelations,
  createSemRelation,
  updateSemRelation,
  updateSemRelationStatus,
  importSemRelationsFromOntology,
  deleteSemRelation,
  replaySemanticSync
} from '../api/semantic';

const APPROVAL_OPTIONS = [
  { label: '草稿 (DRAFT)', value: 'DRAFT' },
  { label: '待审批 (PENDING_APPROVAL)', value: 'PENDING_APPROVAL' },
  { label: '已发布 (PUBLISHED)', value: 'PUBLISHED' },
  { label: '已驳回 (REJECTED)', value: 'REJECTED' },
  { label: '已下线 (OFFLINE)', value: 'OFFLINE' }
];

const activeTab = ref('models');
const loading = ref(false);
const firstLoading = ref(true);
const submitting = ref(false);
const syncReplaying = ref(false);
const importingOntology = ref(false);

const datasets = ref([]);
const datasetLoading = ref(false);
const allModels = ref([]);
const models = ref([]);
const dimensions = ref([]);
const metrics = ref([]);
const relations = ref([]);

const modelQuery = reactive({ keyword: '', approvalStatus: '' });
const dimQuery = reactive({ modelId: null, keyword: '' });
const metricQuery = reactive({ modelId: null, keyword: '', approvalStatus: '' });
const relQuery = reactive({ status: '' });

const initDialogVisible = ref(false);
const initForm = reactive({ datasetId: null, modelCode: '', modelName: '', ontologyObjectCode: '' });

const modelDrawerVisible = ref(false);
const modelForm = reactive({
  id: null, code: '', name: '', datasetId: null, primaryKeyCol: 'id',
  defaultTimeCol: '', ontologyObjectCode: '', defaultFilterSql: '', description: ''
});

const dimDrawerVisible = ref(false);
const dimForm = reactive({
  id: null, modelId: null, code: '', name: '', dimType: 'CATEGORICAL', expr: '',
  dataType: 'STRING', isCommon: 0, conformedKey: '', rlsPolicyKey: '',
  ontologyObjectCode: '', dictMappingJson: '', synonymsJson: ''
});

const metricDrawerVisible = ref(false);
const metricForm = reactive({
  id: null, code: '', name: '', metricType: 'ATOMIC', modelId: null, aggType: 'COUNT',
  aggExpr: '', filterExpr: '', refMetricCodesJson: '', timeDimCode: '',
  allowedDimCodesJson: '', drilldownColumnsJson: '',
  unit: '', precisionScale: 2, formulaDesc: '', synonymsJson: ''
});

const relDrawerVisible = ref(false);
const relForm = reactive({
  id: null, code: '', leftModelId: null, rightModelId: null,
  joinType: 'LEFT', cardinality: '', joinKeysJson: ''
});

const modelPage = reactive({ pageNum: 1, pageSize: 10 });
const dimPage = reactive({ pageNum: 1, pageSize: 10 });
const metricPage = reactive({ pageNum: 1, pageSize: 10 });
const relPage = reactive({ pageNum: 1, pageSize: 10 });

function slicePage(list, page) {
  const start = (Math.max(1, page.pageNum) - 1) * page.pageSize;
  return list.slice(start, start + page.pageSize);
}

const pagedModels = computed(() => slicePage(models.value, modelPage));
const pagedDimensions = computed(() => slicePage(dimensions.value, dimPage));
const pagedMetrics = computed(() => slicePage(metrics.value, metricPage));
const pagedRelations = computed(() => slicePage(relations.value, relPage));

let filterTimer = null;

function scheduleReload(fn, page) {
  if (page) page.pageNum = 1;
  if (filterTimer) {
    clearTimeout(filterTimer);
  }
  filterTimer = setTimeout(() => fn(), 300);
}

watch(() => [modelQuery.keyword, modelQuery.approvalStatus], () => scheduleReload(loadModels, modelPage));
watch(() => [dimQuery.modelId, dimQuery.keyword], () => scheduleReload(loadDimensions, dimPage));
watch(() => [metricQuery.modelId, metricQuery.keyword, metricQuery.approvalStatus], () => scheduleReload(loadMetrics, metricPage));
watch(() => relQuery.status, () => scheduleReload(loadRelations, relPage));
watch(activeTab, (tab) => {
  if (tab === 'models') loadModels();
  else if (tab === 'dimensions') loadDimensions();
  else if (tab === 'metrics') loadMetrics();
  else loadRelations();
});

onBeforeUnmount(() => {
  if (filterTimer) {
    clearTimeout(filterTimer);
  }
});

onMounted(async () => {
  await Promise.all([loadModels(), loadAllModels(), searchDatasets('')]);
  firstLoading.value = false;
});

async function searchDatasets(keyword = '') {
  datasetLoading.value = true;
  try {
    const q = keyword && String(keyword).trim() ? String(keyword).trim() : undefined;
    const res = await listDatasetsForSemantic({ pageNum: 1, pageSize: 100, keyword: q });
    datasets.value = res?.records || res?.list || [];
  } catch {
    datasets.value = [];
  } finally {
    datasetLoading.value = false;
  }
}

async function loadAllModels() {
  try {
    const res = await listSemModels({});
    allModels.value = Array.isArray(res) ? res : [];
  } catch {
    allModels.value = [];
  }
}

async function loadModels() {
  loading.value = true;
  try {
    const res = await listSemModels({ ...modelQuery });
    models.value = Array.isArray(res) ? res : [];
  } finally {
    loading.value = false;
  }
}

async function loadDimensions() {
  loading.value = true;
  try {
    const res = await listSemDimensions({ ...dimQuery });
    dimensions.value = Array.isArray(res) ? res : [];
  } finally {
    loading.value = false;
  }
}

async function loadMetrics() {
  loading.value = true;
  try {
    const res = await listSemMetrics({ ...metricQuery });
    metrics.value = Array.isArray(res) ? res : [];
  } finally {
    loading.value = false;
  }
}

async function loadRelations() {
  loading.value = true;
  try {
    const res = await listSemRelations({ ...relQuery });
    relations.value = Array.isArray(res) ? res : [];
  } finally {
    loading.value = false;
  }
}

function statusLabel(status) {
  const found = APPROVAL_OPTIONS.find(o => o.value === status);
  return found ? found.label.split(' ')[0] : (status || 'DRAFT');
}

function statusTagType(status) {
  if (status === 'PUBLISHED') return 'success';
  if (status === 'PENDING_APPROVAL') return 'warning';
  if (status === 'REJECTED') return 'danger';
  return 'info';
}

function modelNameById(id) {
  if (id === null || id === undefined || id === '') return '-';
  const m = allModels.value.find(item => String(item.id) === String(id))
    || models.value.find(item => String(item.id) === String(id));
  return m ? m.name : '-';
}

function datasetNameById(id) {
  if (id === null || id === undefined || id === '') return '-';
  const ds = datasets.value.find(item => String(item.id) === String(id));
  return ds ? ds.name : '-';
}

function isValidJson(raw, expectArray = false) {
  if (!raw || !String(raw).trim()) return true;
  try {
    const parsed = JSON.parse(raw);
    return expectArray ? Array.isArray(parsed) : typeof parsed === 'object' && parsed !== null;
  } catch {
    return false;
  }
}

function buildApprovalActions(row, handler) {
  return [
    {
      key: 'submit',
      label: '提交审核',
      visible: row.approvalStatus === 'DRAFT' || row.approvalStatus === 'REJECTED',
      handler: () => handler(row, 'PENDING_APPROVAL')
    },
    {
      key: 'approve',
      label: '审批通过',
      tone: 'primary',
      visible: row.approvalStatus === 'PENDING_APPROVAL',
      handler: () => handler(row, 'PUBLISHED')
    },
    {
      key: 'reject',
      label: '驳回',
      visible: row.approvalStatus === 'PENDING_APPROVAL',
      handler: () => handler(row, 'REJECTED')
    },
    {
      key: 'offline',
      label: '下线',
      visible: row.approvalStatus === 'PUBLISHED',
      handler: () => handler(row, 'OFFLINE')
    },
    {
      key: 'republish',
      label: '重新发布',
      tone: 'primary',
      visible: row.approvalStatus === 'OFFLINE',
      handler: () => handler(row, 'PUBLISHED')
    },
    {
      key: 'toDraft',
      label: '退回草稿',
      visible: row.approvalStatus === 'OFFLINE',
      handler: () => handler(row, 'DRAFT')
    }
  ];
}

function getModelRowActions(row) {
  return [
    { key: 'edit', label: '编辑', tone: 'primary', handler: () => openModelDrawer(row) },
    ...buildApprovalActions(row, handleApproveModel),
    { key: 'delete', label: '删除', danger: true, handler: () => handleDeleteModel(row) }
  ];
}

function getDimRowActions(row) {
  return [
    { key: 'edit', label: '编辑', tone: 'primary', handler: () => openDimDrawer(row) },
    { key: 'delete', label: '删除', danger: true, handler: () => handleDeleteDim(row) }
  ];
}

function getMetricRowActions(row) {
  return [
    { key: 'edit', label: '编辑', tone: 'primary', handler: () => openMetricDrawer(row) },
    ...buildApprovalActions(row, handleApproveMetric),
    { key: 'delete', label: '删除', danger: true, handler: () => handleDeleteMetric(row) }
  ];
}

function getRelRowActions(row) {
  return [
    { key: 'edit', label: '核对配置', tone: 'primary', handler: () => openRelDrawer(row) },
    {
      key: 'toggle',
      label: row.status === 'ACTIVE' ? '禁用' : '启用',
      handler: () => handleToggleRelation(row)
    },
    { key: 'delete', label: '删除', danger: true, handler: () => handleDeleteRel(row) }
  ];
}

function trimOrUndefined(val) {
  if (val === null || val === undefined) return undefined;
  const s = String(val).trim();
  return s ? s : undefined;
}

function resetModelForm(row = null) {
  modelForm.id = row ? row.id : null;
  modelForm.code = row?.code || '';
  modelForm.name = row?.name || '';
  modelForm.datasetId = row?.datasetId ?? null;
  modelForm.primaryKeyCol = row?.primaryKeyCol || 'id';
  modelForm.defaultTimeCol = row?.defaultTimeCol || '';
  modelForm.ontologyObjectCode = row?.ontologyObjectCode || '';
  modelForm.defaultFilterSql = row?.defaultFilterSql || '';
  modelForm.description = row?.description || '';
}

function resetDimForm(row = null) {
  dimForm.id = row ? row.id : null;
  dimForm.modelId = row ? (row.modelId ?? null) : dimQuery.modelId;
  dimForm.code = row?.code || '';
  dimForm.name = row?.name || '';
  dimForm.dimType = row?.dimType || 'CATEGORICAL';
  dimForm.expr = row?.expr || '';
  dimForm.dataType = row?.dataType || 'STRING';
  dimForm.isCommon = row?.isCommon ?? 0;
  dimForm.conformedKey = row?.conformedKey || '';
  dimForm.rlsPolicyKey = row?.rlsPolicyKey || '';
  dimForm.ontologyObjectCode = row?.ontologyObjectCode || '';
  dimForm.dictMappingJson = row?.dictMappingJson || '';
  dimForm.synonymsJson = row?.synonymsJson || '';
}

function resetMetricForm(row = null) {
  metricForm.id = row ? row.id : null;
  metricForm.code = row?.code || '';
  metricForm.name = row?.name || '';
  metricForm.metricType = row?.metricType || 'ATOMIC';
  metricForm.modelId = row ? (row.modelId ?? null) : metricQuery.modelId;
  metricForm.aggType = row?.aggType || 'COUNT';
  metricForm.aggExpr = row?.aggExpr || '';
  metricForm.filterExpr = row?.filterExpr || '';
  metricForm.refMetricCodesJson = row?.refMetricCodesJson || '';
  metricForm.timeDimCode = row?.timeDimCode || '';
  metricForm.allowedDimCodesJson = row?.allowedDimCodesJson || '';
  metricForm.drilldownColumnsJson = row?.drilldownColumnsJson || '';
  metricForm.unit = row?.unit || '';
  metricForm.precisionScale = row?.precisionScale ?? 2;
  metricForm.formulaDesc = row?.formulaDesc || '';
  metricForm.synonymsJson = row?.synonymsJson || '';
}

function resetRelForm(row = null) {
  relForm.id = row ? row.id : null;
  relForm.code = row?.code || '';
  relForm.leftModelId = row?.leftModelId ?? null;
  relForm.rightModelId = row?.rightModelId ?? null;
  relForm.joinType = row?.joinType || 'LEFT';
  relForm.cardinality = row?.cardinality || '';
  relForm.joinKeysJson = row?.joinKeysJson || '';
}

function openInitDatasetDialog() {
  initForm.datasetId = null;
  initForm.modelCode = '';
  initForm.modelName = '';
  initForm.ontologyObjectCode = '';
  initDialogVisible.value = true;
}

async function submitInitFromDataset() {
  if (!initForm.datasetId) {
    notifyWarning('请先选择目标数据集');
    return;
  }
  submitting.value = true;
  try {
    const payload = {
      datasetId: initForm.datasetId,
      modelCode: trimOrUndefined(initForm.modelCode),
      modelName: trimOrUndefined(initForm.modelName),
      ontologyObjectCode: trimOrUndefined(initForm.ontologyObjectCode)
    };
    const res = await initSemModelFromDataset(payload);
    initDialogVisible.value = false;
    notifySuccess(`已初始化模型 ${res?.model?.code || ''} 及 ${res?.dimensions?.length || 0} 个默认维度`);
    await Promise.all([loadModels(), loadAllModels()]);
  } finally {
    submitting.value = false;
  }
}

function openModelDrawer(row = null) {
  resetModelForm(row);
  modelDrawerVisible.value = true;
}

async function submitModel() {
  if (!modelForm.code || !modelForm.name || !modelForm.datasetId || !modelForm.primaryKeyCol) {
    notifyWarning('请补全模型编码、名称、数据集与主键列');
    return;
  }
  submitting.value = true;
  try {
    if (modelForm.id) await updateSemModel({ ...modelForm });
    else await createSemModel({ ...modelForm });
    modelDrawerVisible.value = false;
    notifySuccess('语义模型已保存');
    await Promise.all([loadModels(), loadAllModels()]);
  } finally {
    submitting.value = false;
  }
}

async function handleApproveModel(row, targetStatus) {
  await approveSemModel({ id: row.id, targetStatus });
  notifySuccess(`模型状态已流转至 ${targetStatus}`);
  await Promise.all([loadModels(), loadAllModels()]);
}

async function handleDeleteModel(row) {
  try {
    await ElMessageBox.confirm(`确认删除语义模型「${row.name}」？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteSemModel(row.id);
  notifySuccess('已删除');
  await Promise.all([loadModels(), loadAllModels()]);
}

function openDimDrawer(row = null) {
  resetDimForm(row);
  dimDrawerVisible.value = true;
}

async function submitDim() {
  if (!dimForm.modelId || !dimForm.code || !dimForm.name || !dimForm.expr) {
    notifyWarning('请补全模型、维度编码、名称与表达式');
    return;
  }
  if (!isValidJson(dimForm.dictMappingJson, false) || !isValidJson(dimForm.synonymsJson, true)) {
    notifyWarning('枚举映射需为 JSON 对象，同义词需为 JSON 数组');
    return;
  }
  submitting.value = true;
  try {
    if (dimForm.id) await updateSemDimension({ ...dimForm });
    else await createSemDimension({ ...dimForm });
    dimDrawerVisible.value = false;
    notifySuccess('语义维度已保存');
    await loadDimensions();
  } finally {
    submitting.value = false;
  }
}

async function handleDeleteDim(row) {
  try {
    await ElMessageBox.confirm(`确认删除维度「${row.name}」？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteSemDimension(row.id);
  notifySuccess('已删除');
  await loadDimensions();
}

function openMetricDrawer(row = null) {
  resetMetricForm(row);
  metricDrawerVisible.value = true;
}

async function submitMetric() {
  if (!metricForm.code || !metricForm.name || !metricForm.aggExpr) {
    notifyWarning('请补全指标编码、名称与聚合表达式');
    return;
  }
  if (!isValidJson(metricForm.refMetricCodesJson, true)
      || !isValidJson(metricForm.allowedDimCodesJson, true)
      || !isValidJson(metricForm.drilldownColumnsJson, true)
      || !isValidJson(metricForm.synonymsJson, true)) {
    notifyWarning('引用指标、允许维度、下钻列与同义词均需为合法 JSON 数组');
    return;
  }
  submitting.value = true;
  try {
    if (metricForm.id) await updateSemMetric({ ...metricForm });
    else await createSemMetric({ ...metricForm });
    metricDrawerVisible.value = false;
    notifySuccess('语义指标已保存');
    await loadMetrics();
  } finally {
    submitting.value = false;
  }
}

async function handleApproveMetric(row, targetStatus) {
  await approveSemMetric({ id: row.id, targetStatus });
  notifySuccess(`指标状态已流转至 ${targetStatus}`);
  await loadMetrics();
}

async function handleDeleteMetric(row) {
  try {
    await ElMessageBox.confirm(`确认删除指标「${row.name}」？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteSemMetric(row.id);
  notifySuccess('已删除');
  await loadMetrics();
}

function openRelDrawer(row = null) {
  resetRelForm(row);
  relDrawerVisible.value = true;
}

async function submitRel() {
  if (!relForm.code || !relForm.leftModelId || !relForm.rightModelId) {
    notifyWarning('请补全关系编码与左右模型');
    return;
  }
  if (!isValidJson(relForm.joinKeysJson, true)) {
    notifyWarning('joinKeysJson 必须为合法 JSON 数组');
    return;
  }
  submitting.value = true;
  try {
    if (relForm.id) await updateSemRelation({ ...relForm });
    else await createSemRelation({ ...relForm });
    relDrawerVisible.value = false;
    notifySuccess('关联关系已保存');
    await loadRelations();
  } finally {
    submitting.value = false;
  }
}

async function handleToggleRelation(row) {
  const target = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
  if (target === 'ACTIVE') {
    if (!['1:1', 'N:1', '1:N', 'N:M'].includes(row.cardinality || '')
        || !isValidJson(row.joinKeysJson, true)
        || !row.joinKeysJson
        || row.joinKeysJson.trim() === '[]') {
      notifyWarning('启用前请先点击「核对配置」补全合法 cardinality 与非空 joinKeysJson');
      return;
    }
  }
  await updateSemRelationStatus({ id: row.id, status: target });
  notifySuccess(`关联状态已切换为 ${target}`);
  await loadRelations();
}

async function handleImportOntology() {
  importingOntology.value = true;
  try {
    const res = await importSemRelationsFromOntology();
    notifySuccess(`已从 Ontology 导入 ${res?.importedCount || 0} 条 DISABLED 草稿`);
    await loadRelations();
  } finally {
    importingOntology.value = false;
  }
}

async function handleDeleteRel(row) {
  try {
    await ElMessageBox.confirm(`确认删除关联「${row.code}」？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteSemRelation(row.id);
  notifySuccess('已删除');
  await loadRelations();
}

async function handleReplaySync() {
  syncReplaying.value = true;
  try {
    const count = await replaySemanticSync();
    notifySuccess(`补偿同步完成，重放 ${count ?? 0} 条记录`);
  } finally {
    syncReplaying.value = false;
  }
}
</script>

<style scoped>
.semantic-header-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.semantic-tabs {
  flex: 1;
}

.relation-tip {
  margin-bottom: 12px;
}

.unit-precision-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
</style>
