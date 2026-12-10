<template>
  <div class="mcp-eval-page tm-page">
    <div class="page-head ai-card-tech">
      <div>
        <h2 class="page-title">
          平台工具、MCP 与路由评测
        </h2>
        <p class="page-sub">
          统一管理 REST / 系统内置 / MCP 平台工具（支持白名单校验与风险防降级），并持续回归验证 Agent / Skill 路由准确率
        </p>
      </div>
      <div class="head-actions">
        <el-button
          :loading="refreshing"
          @click="handleRefresh"
        >
          <el-icon :class="{ 'is-spinning': spinning }">
            <Refresh />
          </el-icon>
          刷新
        </el-button>
      </div>
    </div>

    <el-tabs
      v-model="activeTab"
      class="ai-card-tech tabs-wrap"
    >
      <!-- Tab 1: MCP 工具源 -->
      <el-tab-pane
        label="MCP 工具源管理"
        name="mcp"
      >
        <div class="tab-toolbar">
          <el-button
            class="ai-btn-primary"
            :icon="Plus"
            @click="openMcpDialog()"
          >
            注册 MCP Server
          </el-button>
          <el-button
            class="ai-btn-secondary"
            :icon="Checked"
            @click="openToolApproveDrawer"
          >
            工具白名单审核（{{ mcpTools.length }}）
          </el-button>
        </div>

        <AiMobileCardList
          v-if="isMobile"
          :data="mcpServers"
          title-prop="name"
          :status-prop="row => ({ label: row.enabled ? '已启用' : '已停用', type: row.enabled ? 'success' : 'info' })"
          :fields="[
            { label: '编码', prop: 'code' },
            { label: '端点 URL', prop: 'endpointUrl' }
          ]"
          :row-actions="row => [
            { key: 'sync', label: '同步工具', tone: 'primary', handler: () => handleSyncMcp(row) },
            { key: 'edit', label: '编辑', tone: 'primary', handler: () => openMcpDialog(row) },
            { key: 'delete', label: '删除', danger: true, handler: () => handleDeleteMcp(row) }
          ]"
          :show-pagination="false"
        />
        <el-table
          v-else
          :data="mcpServers"
          stripe
          style="width: 100%"
        >
          <el-table-column
            prop="code"
            label="编码"
            min-width="140"
            show-overflow-tooltip
          />
          <el-table-column
            prop="name"
            label="名称"
            min-width="140"
            show-overflow-tooltip
          />
          <el-table-column
            prop="endpointUrl"
            label="端点 URL"
            min-width="240"
            show-overflow-tooltip
          />
          <el-table-column
            prop="transport"
            label="传输协议"
            width="150"
            align="center"
          />
          <el-table-column
            label="鉴权凭据"
            width="120"
            align="center"
          >
            <template #default>
              <el-tag
                size="small"
                type="info"
              >
                加密托管
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="240"
            align="center"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                :loading="syncingId === row.id"
                @click="handleSyncTools(row)"
              >
                一键同步工具
              </el-button>
              <el-button
                link
                @click="openMcpDialog(row)"
              >
                编辑
              </el-button>
              <el-button
                link
                type="danger"
                @click="handleDeleteMcp(row)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 2: Agent/Skill 路由回归评测 -->
      <el-tab-pane
        label="路由回归评测"
        name="eval"
      >
        <div class="eval-grid">
          <div class="eval-left">
            <div class="tab-toolbar">
              <el-button
                class="ai-btn-primary"
                :icon="Plus"
                @click="caseDialogVisible = true"
              >
                新增评测用例
              </el-button>
              <el-button
                class="ai-btn-secondary"
                :icon="VideoPlay"
                :loading="runningEval"
                @click="handleRunEval"
              >
                一键跑测
              </el-button>
            </div>
            <AiMobileCardList
              v-if="isMobile"
              :data="evalCases"
              title-prop="question"
              :fields="[
                { label: '期望 Agent', prop: 'expectedAgentCode' },
                { label: '期望 Skill', prop: 'expectedSkillCode' }
              ]"
              :row-actions="row => [{ key: 'delete', label: '删除', danger: true, handler: () => handleDeleteCase(row) }]"
              :show-pagination="false"
            />
            <el-table
              v-else
              :data="evalCases"
              stripe
              style="width: 100%"
            >
              <el-table-column
                prop="question"
                label="标准测试问句"
                min-width="220"
              >
                <template #default="{ row }">
                  <div class="eval-question-text">
                    {{ row.question }}
                  </div>
                </template>
              </el-table-column>
              <el-table-column
                prop="expectedAgentCode"
                label="期望 Agent"
                width="160"
                show-overflow-tooltip
              />
              <el-table-column
                prop="expectedSkillCode"
                label="期望 Skill"
                width="150"
                show-overflow-tooltip
              />
              <el-table-column
                label="操作"
                width="90"
                align="center"
              >
                <template #default="{ row }">
                  <el-button
                    link
                    type="danger"
                    @click="handleDeleteCase(row)"
                  >
                    删除
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <div class="eval-right">
            <h4 class="sub-title">
              历史跑测趋势
            </h4>
            <AiMobileCardList
              v-if="isMobile"
              :data="evalRuns"
              :title-prop="row => formatRunTime(row.createdAt)"
              :fields="[
                { label: '命中率', formatter: row => `${row.accuracy ?? '-'}%` },
                { label: '通过/总数', formatter: row => `${row.passedCount ?? 0} / ${row.totalCount ?? 0}` }
              ]"
              :row-actions="row => [{ key: 'detail', label: '查看详情', tone: 'primary', handler: () => openRunDetail(row) }]"
              :show-pagination="false"
              @row-click="openRunDetail"
            />
            <el-table
              v-else
              :data="evalRuns"
              stripe
              class="eval-runs-table"
              style="width: 100%"
              @row-click="openRunDetail"
            >
              <el-table-column
                label="跑测时间"
                min-width="130"
                show-overflow-tooltip
              >
                <template #default="{ row }">
                  {{ formatRunTime(row.createdAt) }}
                </template>
              </el-table-column>
              <el-table-column
                label="通过/失败"
                width="88"
                align="center"
              >
                <template #default="{ row }">
                  <template v-if="getRunSummary(row).hasDetails">
                    <el-tag
                      type="success"
                      size="small"
                    >
                      {{ getRunSummary(row).passed }}
                    </el-tag>
                    <span class="eval-sep">/</span>
                    <el-tag
                      :type="getRunSummary(row).failed > 0 ? 'danger' : 'info'"
                      size="small"
                    >
                      {{ getRunSummary(row).failed }}
                    </el-tag>
                  </template>
                  <span v-else>{{ row.totalCases ?? '-' }}</span>
                </template>
              </el-table-column>
              <el-table-column
                label="Agent"
                width="78"
                align="center"
              >
                <template #default="{ row }">
                  <el-tag
                    :type="accuracyTagType(row.agentAccuracy)"
                    size="small"
                  >
                    {{ ((row.agentAccuracy || 0) * 100).toFixed(1) }}%
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column
                label="Skill"
                width="78"
                align="center"
              >
                <template #default="{ row }">
                  <el-tag
                    :type="accuracyTagType(row.skillAccuracy)"
                    size="small"
                  >
                    {{ ((row.skillAccuracy || 0) * 100).toFixed(1) }}%
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column
                prop="avgLatencyMs"
                label="耗时(ms)"
                width="82"
                align="center"
              />
              <el-table-column
                label="操作"
                width="84"
                align="center"
                fixed="right"
              >
                <template #default="{ row }">
                  <el-button
                    link
                    type="primary"
                    @click.stop="openRunDetail(row)"
                  >
                    查看详情
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </el-tab-pane>

      <!-- Tab 3: 平台工具管理 -->
      <el-tab-pane
        :label="`平台工具管理 (${allTools.length})`"
        name="tools"
      >
        <div class="tab-toolbar tool-toolbar">
          <el-button
            type="primary"
            @click="openToolDialog()"
          >
            <el-icon><Plus /></el-icon>
            新增 REST 工具
          </el-button>
          <el-input
            v-model="toolFilter.keyword"
            placeholder="搜索编码 / 名称 / 接口路径"
            clearable
            style="width: 240px"
          />
          <el-select
            v-model="toolFilter.sourceType"
            placeholder="来源类型"
            clearable
            style="width: 130px"
          >
            <el-option
              label="REST"
              value="REST"
            />
            <el-option
              label="MCP"
              value="MCP"
            />
            <el-option
              label="系统内置"
              value="BUILTIN"
            />
          </el-select>
          <el-select
            v-model="toolFilter.riskLevel"
            placeholder="风险等级"
            clearable
            style="width: 130px"
          >
            <el-option
              label="READ"
              value="READ"
            />
            <el-option
              label="MEDIUM"
              value="MEDIUM"
            />
            <el-option
              label="HIGH"
              value="HIGH"
            />
          </el-select>
        </div>

        <AiMobileCardList
          v-if="isMobile"
          :data="filteredTools"
          title-prop="name"
          :status-prop="row => ({ label: row.enabled ? '启用' : '停用', type: row.enabled ? 'success' : 'info' })"
          :fields="[
            { label: '工具编码', prop: 'code' },
            { label: '来源', prop: 'sourceType' },
            { label: '风险等级', prop: 'riskLevel' }
          ]"
          :row-actions="row => [
            { key: 'toggle', label: row.enabled ? '停用' : '启用', handler: () => handleToggleTool(row, !row.enabled) },
            { key: 'edit', label: '编辑', tone: 'primary', visible: row.sourceType === 'REST', handler: () => openToolDialog(row) }
          ]"
          :show-pagination="false"
        />
        <el-table
          v-else
          :data="filteredTools"
          stripe
          style="width: 100%"
        >
          <el-table-column
            prop="code"
            label="工具编码"
            min-width="180"
            show-overflow-tooltip
          />
          <el-table-column
            prop="name"
            label="名称"
            min-width="150"
            show-overflow-tooltip
          />
          <el-table-column
            label="来源"
            width="95"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="isBuiltinOntologyTool(row) ? 'info' : row.sourceType === 'MCP' ? 'warning' : 'primary'"
                effect="plain"
              >
                {{ isBuiltinOntologyTool(row) ? '系统内置' : (row.sourceType || 'REST') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="targetService"
            label="目标服务"
            width="135"
            show-overflow-tooltip
          />
          <el-table-column
            label="方法与路径"
            min-width="230"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span>{{ row.httpMethod || 'POST' }} {{ row.endpointPath }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="风险"
            width="90"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="row.riskLevel === 'HIGH' ? 'danger' : row.riskLevel === 'MEDIUM' ? 'warning' : 'success'"
              >
                {{ row.riskLevel }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="requiredPerm"
            label="所需权限"
            width="140"
            show-overflow-tooltip
          />
          <el-table-column
            label="启用"
            width="80"
          >
            <template #default="{ row }">
              <el-switch
                :model-value="row.enabled"
                @change="(val) => handleToggleTool(row, val)"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="130"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                @click="openSchemaPreview(row)"
              >
                Schema
              </el-button>
              <el-button
                v-if="!isBuiltinOntologyTool(row) && row.sourceType === 'REST'"
                link
                type="primary"
                @click="openToolDialog(row)"
              >
                编辑
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- MCP Server 编辑弹窗 -->
    <el-drawer
      v-model="mcpDialogVisible"
      :title="mcpForm.id ? '编辑 MCP Server' : '注册 MCP Server'" size="min(92vw, 540px)"
     class="ai-drawer">
      <el-form
        :model="mcpForm"
        label-position="top"
      >
        <el-form-item label="编码">
          <el-input
            v-model="mcpForm.code"
            :disabled="Boolean(mcpForm.id)"
            placeholder="如 crm-mcp"
          />
        </el-form-item>
        <el-form-item label="名称">
          <el-input
            v-model="mcpForm.name"
            placeholder="CRM 业务 MCP"
          />
        </el-form-item>
        <el-form-item label="端点 URL">
          <el-input
            v-model="mcpForm.endpointUrl"
            placeholder="http://localhost:9000/mcp"
          />
        </el-form-item>
        <el-form-item label="传输协议">
          <el-select
            v-model="mcpForm.transport"
            style="width: 100%"
          >
            <el-option
              label="Streamable HTTP"
              value="STREAMABLE_HTTP"
            />
            <el-option
              label="SSE"
              value="SSE"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="鉴权 Header JSON（留空则不修改，AES-GCM 加密存储）">
          <el-input
            v-model="mcpForm.authHeaderJson"
            type="textarea"
            :rows="2"
            placeholder='{"Authorization":"Bearer xxx"}'
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="mcpDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          @click="handleSaveMcp"
        >
          保存
        </el-button>
      </template>
    </el-drawer>

    <!-- MCP 工具白名单审核抽屉 -->
    <el-drawer
      v-model="toolDrawerVisible"
      title="MCP 同步工具安全审核与放行"
      size="560px"
      class="ai-glass-drawer"
    >
      <el-table
        :data="mcpTools"
        stripe
      >
        <el-table-column
          prop="code"
          label="工具编码"
          min-width="150"
          show-overflow-tooltip
        />
        <el-table-column
          prop="targetService"
          label="来源 Server"
          width="110"
          show-overflow-tooltip
        />
        <el-table-column
          prop="riskLevel"
          label="风险级别"
          width="90"
          align="center"
        />
        <el-table-column
          label="白名单放行"
          width="100"
          align="center"
        >
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              @change="(val) => handleToggleTool(row, val)"
            />
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 新增路由评测用例弹窗 -->
    <el-drawer
      v-model="caseDialogVisible"
      title="新增路由评测用例" size="min(92vw, 500px)"
     class="ai-drawer">
      <el-form
        :model="caseForm"
        label-position="top"
      >
        <el-form-item label="标准问句">
          <el-input
            v-model="caseForm.question"
            placeholder="输入业务测试问题"
          />
        </el-form-item>
        <el-form-item label="期望命中 Agent 编码">
          <el-input
            v-model="caseForm.expectedAgentCode"
            placeholder="如 kb-qa-specialist"
          />
        </el-form-item>
        <el-form-item label="期望命中 Skill 编码（可选）">
          <el-input
            v-model="caseForm.expectedSkillCode"
            placeholder="如 kb-qa-sop"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="caseDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          @click="handleSaveCase"
        >
          保存
        </el-button>
      </template>
    </el-drawer>

    <!-- 新增/编辑 REST 工具弹窗 -->
    <el-drawer
      v-model="toolDialogVisible"
      :title="toolForm.id ? '编辑 REST 平台工具' : '新增 REST 平台工具'" size="min(92vw, 620px)"
     class="ai-drawer">
      <el-form
        :model="toolForm"
        label-position="top"
      >
        <div class="form-row-2">
          <el-form-item label="工具编码">
            <el-input
              v-model="toolForm.code"
              :disabled="Boolean(toolForm.id)"
              placeholder="如 admin_user_access_summary"
            />
          </el-form-item>
          <el-form-item label="工具名称">
            <el-input
              v-model="toolForm.name"
              placeholder="简明中文名称"
            />
          </el-form-item>
        </div>
        <el-form-item label="功能描述（供 Agent 推理选用）">
          <el-input
            v-model="toolForm.description"
            type="textarea"
            :rows="2"
            placeholder="说明该工具的适用场景、输入要求与返回值概要"
          />
        </el-form-item>
        <div class="form-row-3">
          <el-form-item label="目标服务（白名单）">
            <el-select
              v-model="toolForm.targetService"
              style="width: 100%"
            >
              <el-option
                v-for="svc in allowedServices"
                :key="svc"
                :label="svc"
                :value="svc"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="HTTP 方法">
            <el-select
              v-model="toolForm.httpMethod"
              style="width: 100%"
            >
              <el-option
                label="POST"
                value="POST"
              />
              <el-option
                label="GET"
                value="GET"
              />
              <el-option
                label="PUT"
                value="PUT"
              />
              <el-option
                label="DELETE"
                value="DELETE"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="风险等级">
            <el-select
              v-model="toolForm.riskLevel"
              style="width: 100%"
            >
              <el-option
                label="READ"
                value="READ"
                :disabled="toolForm.originalRiskLevel === 'HIGH'"
              />
              <el-option
                label="MEDIUM"
                value="MEDIUM"
                :disabled="toolForm.originalRiskLevel === 'HIGH'"
              />
              <el-option
                label="HIGH"
                value="HIGH"
              />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="接口路径（须以 /api/ 开头）">
          <el-input
            v-model="toolForm.endpointPath"
            placeholder="/api/admin/user/access-summary"
          />
        </el-form-item>
        <div class="form-row-2">
          <el-form-item label="所需按钮权限（可选）">
            <el-input
              v-model="toolForm.requiredPerm"
              placeholder="如 user:view"
            />
          </el-form-item>
          <el-form-item label="关联本体类（可选）">
            <el-input
              v-model="toolForm.ontologyClassCode"
              placeholder="如 User / Role / KnowledgeBase"
            />
          </el-form-item>
        </div>
        <el-form-item label="入参 JSON Schema">
          <el-input
            v-model="toolForm.inputSchemaJson"
            type="textarea"
            :rows="5"
            class="mono-input"
            placeholder="{&quot;type&quot;:&quot;object&quot;,&quot;properties&quot;:{}}"
          />
        </el-form-item>
        <el-form-item label="请求体模板（可选，JSON）">
          <el-input
            v-model="toolForm.requestBodyTemplate"
            type="textarea"
            :rows="4"
            class="mono-input"
            placeholder="{&quot;params&quot;: {{params}}, &quot;approvalTicketId&quot;: {{approvalTicketId}}}"
          />
          <p class="form-hint">
            支持 <code v-pre>{{name}}</code> / <code v-pre>{{params}}</code> / <code v-pre>{{rest}}</code>
            占位符；留空表示把路径参数之外的入参原样作为请求体。路径占位符（如 <code v-pre>{classCode}</code>）会自动从请求体剔除。
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="toolDialogVisible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="savingTool"
          @click="handleSaveTool"
        >
          保存
        </el-button>
      </template>
    </el-drawer>

    <!-- 工具 Schema 预览弹窗 -->
    <el-drawer
      v-model="schemaDialogVisible"
      :title="`入参 Schema：${schemaPreview.name}`" size="min(92vw, 560px)"
     class="ai-drawer">
      <pre class="schema-pre">{{ schemaPreview.json }}</pre>
    </el-drawer>

    <!-- 路由评测跑测详情弹窗 -->
    <el-dialog
      v-model="runDetailVisible"
      :title="`跑测详情${selectedRun?.createdAt ? ` · ${formatRunTime(selectedRun.createdAt)}` : ''}`"
      width="min(92vw, 980px)"
      class="ai-dialog"
    >
      <div
        v-if="selectedRun"
        class="run-detail-wrap"
      >
        <div class="run-summary-bar">
          <div class="run-stat">
            <span class="run-stat-label">总用例</span>
            <strong class="run-stat-val">{{ selectedRun.totalCases ?? selectedRunDetails.length }}</strong>
          </div>
          <div class="run-stat">
            <span class="run-stat-label">通过</span>
            <strong class="run-stat-val run-stat-pass">{{ selectedRunSummary.passed }}</strong>
          </div>
          <div class="run-stat">
            <span class="run-stat-label">失败</span>
            <strong class="run-stat-val run-stat-fail">{{ selectedRunSummary.failed }}</strong>
          </div>
          <div class="run-stat">
            <span class="run-stat-label">Agent 命中率</span>
            <el-tag
              :type="accuracyTagType(selectedRun.agentAccuracy)"
              size="small"
            >
              {{ ((selectedRun.agentAccuracy || 0) * 100).toFixed(1) }}%
            </el-tag>
          </div>
          <div class="run-stat">
            <span class="run-stat-label">Skill 命中率</span>
            <el-tag
              :type="accuracyTagType(selectedRun.skillAccuracy)"
              size="small"
            >
              {{ ((selectedRun.skillAccuracy || 0) * 100).toFixed(1) }}%
            </el-tag>
          </div>
          <div class="run-stat">
            <span class="run-stat-label">平均耗时</span>
            <strong class="run-stat-val">{{ selectedRun.avgLatencyMs ?? 0 }} ms</strong>
          </div>
        </div>

        <div class="run-detail-toolbar">
          <el-radio-group
            v-model="runDetailFilter"
            size="small"
          >
            <el-radio-button value="all">
              全部 ({{ selectedRunDetails.length }})
            </el-radio-button>
            <el-radio-button value="failed">
              仅失败 ({{ selectedRunSummary.failed }})
            </el-radio-button>
            <el-radio-button value="passed">
              仅通过 ({{ selectedRunSummary.passed }})
            </el-radio-button>
          </el-radio-group>
        </div>

        <el-empty
          v-if="selectedRunDetails.length === 0"
          description="该次跑测暂无逐条明细记录"
        />

        <el-table
          v-else
          :data="filteredRunDetails"
          stripe
          border
          max-height="460"
          style="width: 100%"
        >
          <el-table-column
            label="结果"
            width="84"
            align="center"
          >
            <template #default="{ row }">
              <el-tag
                :type="isCasePassed(row) ? 'success' : 'danger'"
                size="small"
              >
                {{ isCasePassed(row) ? '通过' : '失败' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            prop="question"
            label="标准测试问句"
            min-width="220"
          >
            <template #default="{ row }">
              <div class="eval-question-text">
                {{ row.question }}
              </div>
            </template>
          </el-table-column>
          <el-table-column
            label="Agent 路由（期望 / 实际）"
            min-width="210"
          >
            <template #default="{ row }">
              <div class="diff-cell">
                <div class="diff-line">
                  <span class="diff-label">期望</span>
                  <span class="diff-code">{{ row.expectedAgent || '-' }}</span>
                </div>
                <div class="diff-line">
                  <span class="diff-label">实际</span>
                  <el-tag
                    :type="row.agentMatch ? 'success' : 'danger'"
                    size="small"
                  >
                    {{ row.actualAgent || '(空)' }}
                  </el-tag>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            label="Skill 路由（期望 / 实际）"
            min-width="210"
          >
            <template #default="{ row }">
              <div
                v-if="row.expectedSkill"
                class="diff-cell"
              >
                <div class="diff-line">
                  <span class="diff-label">期望</span>
                  <span class="diff-code">{{ row.expectedSkill }}</span>
                </div>
                <div class="diff-line">
                  <span class="diff-label">实际</span>
                  <el-tag
                    :type="row.skillMatch ? 'success' : 'danger'"
                    size="small"
                  >
                    {{ row.actualSkill || '(空)' }}
                  </el-tag>
                </div>
              </div>
              <div
                v-else
                class="diff-cell"
              >
                <span class="diff-muted">未要求（实际: {{ row.actualSkill || '无' }}）</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="latencyMs"
            label="耗时(ms)"
            width="95"
            align="center"
          />
        </el-table>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { notifyLongTask, notifySuccess, notifyWarning } from '@web/shared/utils/notify';
import { Checked, Plus, Refresh, VideoPlay } from '@element-plus/icons-vue';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import {
  listMcpServers,
  saveMcpServer,
  syncMcpTools,
  deleteMcpServer,
  listTools,
  toggleTool,
  saveTool,
  listRouteEvalCases,
  createRouteEvalCase,
  deleteRouteEvalCase,
  runRouteEval,
  listRouteEvalRuns
} from '@web/shared/src/api/agent';
import { useRefreshSpin } from '@web/shared/src/utils/formUX';

const activeTab = ref('mcp');
const refreshing = ref(false);
const syncingId = ref(null);
const runningEval = ref(false);
const mcpDialogVisible = ref(false);
const toolDrawerVisible = ref(false);
const caseDialogVisible = ref(false);
const runDetailVisible = ref(false);
const selectedRun = ref(null);
const runDetailFilter = ref('all');

const mcpServers = ref([]);
const allTools = ref([]);
const evalCases = ref([]);
const evalRuns = ref([]);

const mcpTools = computed(() => allTools.value.filter((t) => t.sourceType === 'MCP'));

const BUILTIN_ONTOLOGY_CODES = new Set([
  'ontology_resolve_context',
  'ontology_list_actions',
  'ontology_preview_objects',
  'ontology_action_dry_run',
  'ontology_action_dispatch'
]);

const allowedServices = [
  'admin-api',
  'kb-service',
  'monitor-service',
  'ontology-service',
  'data-warehouse',
  'data-bi',
  'ai-gateway-service',
  'ai-agent-service'
];

const toolFilter = reactive({
  keyword: '',
  sourceType: '',
  riskLevel: ''
});

const toolDialogVisible = ref(false);
const savingTool = ref(false);
const schemaDialogVisible = ref(false);
const schemaPreview = reactive({ name: '', json: '' });

const toolForm = reactive({
  id: null,
  code: '',
  name: '',
  description: '',
  targetService: 'admin-api',
  httpMethod: 'POST',
  endpointPath: '/api/',
  riskLevel: 'READ',
  originalRiskLevel: 'READ',
  requiredPerm: '',
  ontologyClassCode: '',
  inputSchemaJson: '{"type":"object","properties":{}}',
  requestBodyTemplate: '',
  enabled: true
});

function isBuiltinOntologyTool(row) {
  return BUILTIN_ONTOLOGY_CODES.has(row?.code);
}

const filteredTools = computed(() => {
  const kw = toolFilter.keyword.trim().toLowerCase();
  return allTools.value.filter((t) => {
    if (toolFilter.sourceType === 'BUILTIN' && !isBuiltinOntologyTool(t)) return false;
    if (toolFilter.sourceType && toolFilter.sourceType !== 'BUILTIN') {
      if (isBuiltinOntologyTool(t) || t.sourceType !== toolFilter.sourceType) return false;
    }
    if (toolFilter.riskLevel && t.riskLevel !== toolFilter.riskLevel) return false;
    if (!kw) return true;
    return [t.code, t.name, t.endpointPath, t.targetService]
      .filter(Boolean)
      .some((v) => String(v).toLowerCase().includes(kw));
  });
});

const mcpForm = reactive({
  id: null,
  code: '',
  name: '',
  endpointUrl: '',
  transport: 'STREAMABLE_HTTP',
  authHeaderJson: ''
});

const caseForm = reactive({
  question: '',
  expectedAgentCode: '',
  expectedSkillCode: ''
});

const { spinning, triggerSpin } = useRefreshSpin();

async function loadAll() {
  const [servers, tools, cases, runs] = await Promise.all([
    listMcpServers({}),
    listTools({}),
    listRouteEvalCases(),
    listRouteEvalRuns()
  ]);
  mcpServers.value = servers || [];
  allTools.value = tools || [];
  evalCases.value = cases || [];
  evalRuns.value = runs || [];
}

async function handleRefresh() {
  refreshing.value = true;
  triggerSpin();
  try {
    await loadAll();
  } finally {
    refreshing.value = false;
  }
}

function openMcpDialog(row) {
  if (row) {
    Object.assign(mcpForm, {
      id: row.id,
      code: row.code,
      name: row.name,
      endpointUrl: row.endpointUrl,
      transport: row.transport || 'STREAMABLE_HTTP',
      authHeaderJson: ''
    });
  } else {
    Object.assign(mcpForm, {
      id: null,
      code: '',
      name: '',
      endpointUrl: '',
      transport: 'STREAMABLE_HTTP',
      authHeaderJson: ''
    });
  }
  mcpDialogVisible.value = true;
}

async function handleSaveMcp() {
  await saveMcpServer({ ...mcpForm });
  notifySuccess('MCP Server 已保存');
  mcpDialogVisible.value = false;
  await loadAll();
}

async function handleSyncTools(row) {
  syncingId.value = row.id;
  try {
    const synced = (await syncMcpTools(row.id)) || [];
    notifyLongTask({ type: 'success',
      title: 'MCP 工具同步完成',
      message: `拉取 ${synced.length} 个工具（默认禁用且标为 WRITE），请审核放行`
    });
    await loadAll();
  } finally {
    syncingId.value = null;
  }
}

async function handleDeleteMcp(row) {
  try {
    await ElMessageBox.confirm(`确认删除 MCP Server「${row.name}」？`, '删除确认', { type: 'warning' });
  } catch (err) {
    if (err === 'cancel' || err === 'close') return;
    throw err;
  }
  await deleteMcpServer(row.id);
  notifySuccess('已删除');
  await loadAll();
}

function openToolApproveDrawer() {
  toolDrawerVisible.value = true;
}

async function handleToggleTool(row, val) {
  await toggleTool(row.id, val);
  row.enabled = val;
  notifySuccess(val ? '已放行启用' : '已禁用');
}

function openToolDialog(row) {
  if (row) {
    let formattedSchema = row.inputSchemaJson || '{"type":"object","properties":{}}';
    try {
      formattedSchema = JSON.stringify(JSON.parse(formattedSchema), null, 2);
    } catch {
      // keep raw
    }
    Object.assign(toolForm, {
      id: row.id,
      code: row.code,
      name: row.name,
      description: row.description,
      targetService: row.targetService || 'admin-api',
      httpMethod: row.httpMethod || 'POST',
      endpointPath: row.endpointPath || '/api/',
      riskLevel: row.riskLevel || 'READ',
      originalRiskLevel: row.riskLevel || 'READ',
      requiredPerm: row.requiredPerm || '',
      ontologyClassCode: row.ontologyClassCode || '',
      inputSchemaJson: formattedSchema,
      requestBodyTemplate: formatTemplate(row.requestBodyTemplate),
      enabled: row.enabled !== false
    });
  } else {
    Object.assign(toolForm, {
      id: null,
      code: '',
      name: '',
      description: '',
      targetService: 'admin-api',
      httpMethod: 'POST',
      endpointPath: '/api/',
      riskLevel: 'READ',
      originalRiskLevel: 'READ',
      requiredPerm: '',
      ontologyClassCode: '',
      inputSchemaJson: '{\n  "type": "object",\n  "properties": {}\n}',
      requestBodyTemplate: '',
      enabled: true
    });
  }
  toolDialogVisible.value = true;
}

function formatTemplate(raw) {
  if (!raw || !String(raw).trim()) return '';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return String(raw);
  }
}

function validateBodyTemplate(template) {
  const text = String(template || '').trim();
  if (!text) return null;
  const probe = text.replace(/\{\{[A-Za-z0-9_]+\}\}/g, 'null');
  let parsed;
  try {
    parsed = JSON.parse(probe);
  } catch {
    return '请求体模板在占位符替换后不是合法 JSON';
  }
  if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return '请求体模板必须是一个 JSON 对象';
  }
  return null;
}

async function handleSaveTool() {
  if (!toolForm.code.trim() || !toolForm.name.trim() || !toolForm.endpointPath.trim()) {
    notifyWarning('请填写工具编码、名称与接口路径');
    return;
  }
  try {
    JSON.parse(toolForm.inputSchemaJson || '{}');
  } catch {
    notifyWarning('入参 JSON Schema 格式不合法');
    return;
  }
  const templateError = validateBodyTemplate(toolForm.requestBodyTemplate);
  if (templateError) {
    notifyWarning(templateError);
    return;
  }
  savingTool.value = true;
  try {
    await saveTool({
      id: toolForm.id,
      code: toolForm.code.trim(),
      name: toolForm.name.trim(),
      description: toolForm.description.trim() || toolForm.name.trim(),
      targetService: toolForm.targetService,
      httpMethod: toolForm.httpMethod,
      endpointPath: toolForm.endpointPath.trim(),
      riskLevel: toolForm.riskLevel,
      requiredPerm: toolForm.requiredPerm.trim(),
      ontologyClassCode: toolForm.ontologyClassCode.trim(),
      inputSchemaJson: toolForm.inputSchemaJson,
      requestBodyTemplate: toolForm.requestBodyTemplate.trim(),
      enabled: toolForm.enabled
    });
    notifySuccess('工具配置已保存');
    toolDialogVisible.value = false;
    await loadAll();
  } finally {
    savingTool.value = false;
  }
}

function openSchemaPreview(row) {
  schemaPreview.name = row.name || row.code;
  try {
    schemaPreview.json = JSON.stringify(JSON.parse(row.inputSchemaJson || '{}'), null, 2);
  } catch {
    schemaPreview.json = row.inputSchemaJson || '{}';
  }
  schemaDialogVisible.value = true;
}

async function handleSaveCase() {
  await createRouteEvalCase({ ...caseForm });
  notifySuccess('评测用例已添加');
  caseDialogVisible.value = false;
  Object.assign(caseForm, { question: '', expectedAgentCode: '', expectedSkillCode: '' });
  await loadAll();
}

async function handleDeleteCase(row) {
  await deleteRouteEvalCase(row.id);
  notifySuccess('已删除');
  await loadAll();
}

function parseRunDetails(run) {
  if (!run?.detailJson) return [];
  try {
    const parsed = typeof run.detailJson === 'string' ? JSON.parse(run.detailJson) : run.detailJson;
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function isCasePassed(row) {
  const agentOk = Boolean(row?.agentMatch);
  const skillOk = row?.expectedSkill ? Boolean(row?.skillMatch) : true;
  return agentOk && skillOk;
}

function getRunSummary(run) {
  const details = parseRunDetails(run);
  if (!details.length) {
    return { hasDetails: false, passed: 0, failed: 0 };
  }
  const passed = details.filter(isCasePassed).length;
  return {
    hasDetails: true,
    passed,
    failed: details.length - passed
  };
}

function accuracyTagType(val) {
  const num = Number(val || 0);
  if (num >= 0.9) return 'success';
  if (num >= 0.6) return 'warning';
  return 'danger';
}

function formatRunTime(val) {
  if (!val) return '-';
  return String(val).replace('T', ' ').slice(0, 19);
}

const selectedRunDetails = computed(() => parseRunDetails(selectedRun.value));
const selectedRunSummary = computed(() => getRunSummary(selectedRun.value));
const filteredRunDetails = computed(() => {
  if (runDetailFilter.value === 'failed') {
    return selectedRunDetails.value.filter((d) => !isCasePassed(d));
  }
  if (runDetailFilter.value === 'passed') {
    return selectedRunDetails.value.filter(isCasePassed);
  }
  return selectedRunDetails.value;
});

function openRunDetail(row) {
  selectedRun.value = row;
  runDetailFilter.value = getRunSummary(row).failed > 0 ? 'failed' : 'all';
  runDetailVisible.value = true;
}

async function handleRunEval() {
  runningEval.value = true;
  try {
    const run = await runRouteEval();
    notifyLongTask({
      type: 'success',
      title: '路由回归评测完成',
      message: `Agent 命中率 ${((run?.agentAccuracy || 0) * 100).toFixed(1)}%`
    });
    await loadAll();
    if (run) {
      openRunDetail(run);
    }
  } finally {
    runningEval.value = false;
  }
}

onMounted(loadAll);
</script>

<style scoped>
.mcp-eval-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.page-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-radius: var(--ai-radius-card, 0);
}

.page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.page-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.tabs-wrap {
  padding: 16px 20px;
  border-radius: var(--ai-radius-card, 0);
}

.tab-toolbar {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.eval-grid {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  gap: 16px;
}

.eval-left,
.eval-right {
  min-width: 0;
}

.eval-runs-table {
  cursor: pointer;
}

.eval-question-text {
  white-space: normal;
  overflow-wrap: anywhere;
  line-height: 1.5;
}

@media (width <= 1200px) {
  .eval-grid {
    grid-template-columns: 1fr;
  }
}

.sub-title {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--ai-text-primary);
}

.tool-toolbar {
  flex-wrap: wrap;
  align-items: center;
}

.form-row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.form-row-3 {
  display: grid;
  grid-template-columns: 1.2fr 0.9fr 0.9fr;
  gap: 12px;
}

.mono-input :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.form-hint {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--ai-text-muted, #6b7280);
}

.form-hint code {
  padding: 0 4px;
  border-radius: 4px;
  background: var(--ai-bg-faint, rgba(0, 0, 0, 0.04));
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.schema-pre {
  margin: 0;
  padding: 12px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  border-radius: 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 420px;
}

.eval-sep {
  margin: 0 4px;
  color: var(--ai-text-muted);
}

.run-detail-wrap {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.run-summary-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 16px 24px;
  padding: 12px 16px;
  background: var(--ai-bg-faint);
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-card, 0);
}

.run-stat {
  display: flex;
  align-items: center;
  gap: 8px;
}

.run-stat-label {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.run-stat-val {
  font-size: 15px;
  color: var(--ai-text-primary);
}

.run-stat-pass {
  color: var(--el-color-success);
}

.run-stat-fail {
  color: var(--el-color-danger);
}

.run-detail-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.diff-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.diff-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.diff-label {
  font-size: 12px;
  color: var(--ai-text-secondary);
  flex-shrink: 0;
}

.diff-code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--ai-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diff-muted {
  font-size: 12px;
  color: var(--ai-text-muted);
}

@media (max-width: 767.98px) {
  .page-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 10px;
  }
  .eval-form-grid,
  .eval-summary-grid,
  .detail-diff-grid {
    grid-template-columns: 1fr;
  }
}
</style>
