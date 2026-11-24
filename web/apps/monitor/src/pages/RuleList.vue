<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控规则页：Figma 65:2；字段/交互对齐 V1 RuleList（ADV-118） -->
<template>
  <div class="monitor-page">
    <section class="monitor-filter-card">
      <el-form
        :model="query"
        class="monitor-filter-form"
        @submit.prevent
      >
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="名称 / 描述"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select
            v-model="query.alertType"
            placeholder="全部"
            clearable
            style="width: 150px"
          >
            <el-option
              label="自定义数据集指标"
              value="DATASET"
            />
            <el-option
              label="系统预置告警"
              value="SYSTEM"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select
            v-model="query.enabled"
            placeholder="全部"
            clearable
            style="width: 120px"
          >
            <el-option
              label="启用"
              :value="1"
            />
            <el-option
              label="禁用"
              :value="0"
            />
          </el-select>
        </el-form-item>
        <div class="monitor-filter-actions">
          <el-button
            type="primary"
            :loading="loading"
            :disabled="loading"
            @click="handleSearch"
          >
            <el-icon><Search /></el-icon>
            <span>搜索</span>
          </el-button>
          <el-button @click="handleReset">
            <el-icon><RefreshLeft /></el-icon>
            <span>重置</span>
          </el-button>
        </div>
      </el-form>
    </section>

    <section class="monitor-card monitor-table-card">
      <div class="monitor-toolbar">
        <el-button
          v-if="canAdd"
          type="primary"
          @click="openCreate"
        >
          <el-icon><Plus /></el-icon>
          <span>新建规则</span>
        </el-button>
      </div>

      <div class="monitor-table-wrap">
        <div
          v-if="loading && !list.length"
          class="monitor-skeleton"
          aria-label="规则加载中"
        >
          <div
            v-for="index in 5"
            :key="index"
            class="monitor-skeleton__row"
          />
        </div>
        <el-table
          v-else
          v-loading="loading"
          :data="list"
          row-key="id"
          class="monitor-table"
          element-loading-text="加载中..."
        >
          <el-table-column
            prop="name"
            label="规则名称"
            width="140"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-strong">{{ row.name || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="description"
            label="规则描述"
            min-width="160"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.description || '-' }}
            </template>
          </el-table-column>
          <el-table-column
            label="类型"
            width="170"
            align="center"
          >
            <template #default="{ row }">
              <span class="monitor-cell-stack">
                <span
                  class="pill"
                  :class="row.alertType === 'SYSTEM' ? 'pill--danger' : 'pill--info'"
                >{{ alertTypeLabel(row.alertType) }}</span>
                <span
                  v-if="row.systemPreset === 1"
                  class="pill pill--warning"
                >预置</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column
            label="等级"
            width="80"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="`pill--${levelTone(row.alertLevel)}`"
              >{{ levelLabel(row.alertLevel) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="数据集"
            min-width="160"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="row.alertType === 'SYSTEM' ? 'pill--neutral' : 'pill--success'"
              >{{ getDatasetName(row) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="指标配置"
            min-width="240"
          >
            <template #default="{ row }">
              <span
                v-if="parseMetricFields(row.metricFields).length"
                class="monitor-cell-stack"
              >
                <span
                  v-for="(metric, index) in parseMetricFields(row.metricFields)"
                  :key="index"
                  class="pill pill--success"
                  :title="metricText(metric)"
                >{{ metricText(metric) }}</span>
              </span>
              <span v-else>-</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="cronExpression"
            label="Cron 表达式"
            min-width="150"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-muted">{{ row.cronExpression || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="通知次数"
            width="130"
            align="center"
          >
            <template #default="{ row }">
              {{ row.notificationCount || 0 }} / {{ row.notificationLimit > 0 ? row.notificationLimit : '不限' }}
            </template>
          </el-table-column>
          <el-table-column
            label="状态"
            width="100"
            align="center"
          >
            <template #default="{ row }">
              <el-switch
                v-if="canToggle"
                v-model="row.enabled"
                :active-value="1"
                :inactive-value="0"
                :loading="toggleLoading === row.id"
                :disabled="toggleLoading !== '' && toggleLoading !== row.id"
                @change="(value) => handleToggleEnabled(row, value)"
              />
              <span
                v-else
                class="pill"
                :class="row.enabled === 1 ? 'pill--success' : 'pill--neutral'"
              >{{ row.enabled === 1 ? '启用' : '禁用' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="最后执行"
            width="170"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="row.lastRunTime ? 'pill--neutral' : 'pill--warning'"
              >{{ formatTime(row.lastRunTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="440"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  :disabled="Boolean(rowAction)"
                  @click="openDetail(row)"
                >
                  详情
                </el-button>
                <el-button
                  v-if="canEdit"
                  link
                  :disabled="Boolean(rowAction)"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="canExecute"
                  link
                  :loading="rowAction === `exec:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `exec:${row.id}`"
                  @click="handleExecuteNow(row)"
                >
                  立即执行
                </el-button>
                <el-button
                  link
                  :disabled="Boolean(rowAction)"
                  @click="openRecords(row)"
                >
                  执行记录
                </el-button>
                <el-button
                  v-if="canEdit"
                  link
                  :loading="rowAction === `reset:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `reset:${row.id}`"
                  @click="handleResetCount(row)"
                >
                  重置通知次数
                </el-button>
                <el-button
                  v-if="canDelete && row.systemPreset !== 1"
                  link
                  class="is-danger"
                  :loading="rowAction === `del:${row.id}`"
                  :disabled="Boolean(rowAction) && rowAction !== `del:${row.id}`"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              class="monitor-empty"
              :title="error ? '监控规则加载失败' : '暂无监控规则'"
              :description="error ? error : '调整筛选条件后重试，或新建第一条监控规则。'"
            >
              <el-button
                v-if="error"
                type="primary"
                plain
                @click="load()"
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

        <div
          v-if="total > 0"
          class="monitor-pagination"
        >
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="handleSizeChange"
            @current-change="handlePageChange"
          />
        </div>
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      class="monitor-dialog"
      :title="dialogTitle"
      width="700px"
      top="6vh"
      :close-on-click-modal="false"
      :before-close="handleDialogClose"
      @closed="handleDialogClosed"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="130px"
        @submit.prevent
      >
        <el-form-item
          label="规则名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            placeholder="请输入规则名称"
            maxlength="100"
            show-word-limit
          />
        </el-form-item>
        <el-form-item
          label="任务描述"
          prop="description"
        >
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="请输入任务描述"
          />
        </el-form-item>
        <el-form-item
          label="告警方式"
          prop="alertMethods"
        >
          <el-checkbox-group v-model="form.alertMethods">
            <el-checkbox value="SITE_POPUP">
              站内弹窗通知
            </el-checkbox>
            <el-checkbox value="SITE_GLOBAL">
              站内全局提示
            </el-checkbox>
            <el-checkbox value="EMAIL">
              邮箱通知
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item
          label="告警等级"
          prop="alertLevel"
        >
          <el-radio-group v-model="form.alertLevel">
            <el-radio value="LOW">
              一般
            </el-radio>
            <el-radio value="MEDIUM">
              重要
            </el-radio>
            <el-radio value="HIGH">
              紧急
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item
          label="告警类型"
          prop="alertType"
        >
          <el-select
            v-model="form.alertType"
            style="width: 100%"
            :disabled="form.systemPreset === 1"
            @change="handleAlertTypeChange"
          >
            <el-option
              label="自定义数据集指标"
              value="DATASET"
            />
            <el-option
              label="系统预置告警"
              value="SYSTEM"
            />
          </el-select>
          <div
            v-if="form.systemPreset === 1"
            class="monitor-form-tip"
          >
            系统预置规则：不允许修改类型或删除，可调整等级/方式/渠道/启停。
          </div>
        </el-form-item>
        <el-form-item
          v-if="hasSiteMethod"
          label="告警位置"
          prop="alertPosition"
        >
          <el-select
            v-model="form.alertPosition"
            style="width: 100%"
          >
            <el-option
              label="顶部提示条"
              value="TOP"
            />
            <el-option
              label="右上角弹窗"
              value="TOP_RIGHT"
            />
            <el-option
              label="右下角弹窗"
              value="BOTTOM_RIGHT"
            />
            <el-option
              label="居中弹窗"
              value="CENTER"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="form.alertType !== 'SYSTEM'"
          label="数据集"
          prop="datasetId"
        >
          <el-select
            v-model="form.datasetId"
            filterable
            placeholder="请选择数据仓库数据集"
            style="width: 100%"
            :loading="datasetOptionsLoading"
            @change="handleDatasetChange"
          >
            <el-option
              v-for="dataset in datasetList"
              :key="dataset.id"
              :label="dataset.name"
              :value="dataset.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="form.alertType !== 'SYSTEM'"
          label="执行身份"
        >
          <el-input
            :model-value="execUserLabel"
            disabled
          />
          <div class="monitor-form-tip">
            定时执行时以该身份取数，数据集中的「当前用户 / 本部门 / 本部门及下级部门」参数均按此解析
          </div>
        </el-form-item>
        <el-form-item
          v-if="form.alertMethods.includes('EMAIL') || form.systemPreset === 1"
          label="通知接收渠道"
          prop="channelIds"
        >
          <el-select
            v-model="form.channelIds"
            multiple
            filterable
            placeholder="请选择一个或多个接收渠道"
            style="width: 100%"
            :loading="channelOptionsLoading"
          >
            <el-option
              v-for="channel in channelList"
              :key="channel.id"
              :label="formatChannelLabel(channel)"
              :value="String(channel.id)"
            />
          </el-select>
          <div class="monitor-form-tip">
            规则只绑定接收渠道；邮件统一使用“发送渠道”的 SMTP 配置；系统消息渠道把告警定向发给渠道里配置的接收人。
          </div>
        </el-form-item>
        <el-form-item
          label="通知总次数"
          prop="notificationLimit"
        >
          <el-input-number
            v-model="form.notificationLimit"
            :min="0"
            :precision="0"
          />
          <span class="monitor-form-tip monitor-form-tip--inline">0 表示不限制；达到次数后不再通知</span>
        </el-form-item>
        <el-form-item
          label="指标配置"
          prop="metrics"
        >
          <el-table
            :data="form.metrics"
            max-height="240"
            border
            class="metrics-table"
          >
            <el-table-column
              prop="metricName"
              label="指标名称"
              min-width="110"
            >
              <template #default="{ row }">
                <el-input
                  v-model="row.metricName"
                  :disabled="form.alertType === 'SYSTEM'"
                  :placeholder="form.alertType === 'SYSTEM' ? '' : '订单总量'"
                />
              </template>
            </el-table-column>
            <el-table-column
              v-if="form.alertType === 'SYSTEM'"
              prop="field"
              label="预置告警项"
              min-width="190"
            >
              <template #default="{ row }">
                <el-select
                  v-model="row.field"
                  placeholder="请选择系统告警指标"
                  style="width: 100%"
                  @change="handleSystemMetricChange(row)"
                >
                  <el-option-group label="连接状态">
                    <el-option
                      v-for="metric in SYSTEM_METRICS.CONNECTION"
                      :key="metric.key"
                      :label="metric.label"
                      :value="metric.key"
                    />
                  </el-option-group>
                  <el-option-group label="性能指标">
                    <el-option
                      v-for="metric in SYSTEM_METRICS.PERFORMANCE"
                      :key="metric.key"
                      :label="metric.label"
                      :value="metric.key"
                    />
                  </el-option-group>
                  <el-option-group label="安全与权限">
                    <el-option
                      v-for="metric in SYSTEM_METRICS.SECURITY"
                      :key="metric.key"
                      :label="metric.label"
                      :value="metric.key"
                    />
                  </el-option-group>
                  <el-option-group label="消息队列">
                    <el-option
                      v-for="metric in SYSTEM_METRICS.MQ"
                      :key="metric.key"
                      :label="metric.label"
                      :value="metric.key"
                    />
                  </el-option-group>
                </el-select>
              </template>
            </el-table-column>
            <el-table-column
              v-if="form.alertType !== 'SYSTEM'"
              prop="field"
              label="指标字段"
              min-width="150"
            >
              <template #default="{ row }">
                <el-select
                  v-model="row.field"
                  placeholder="请选择数据集字段"
                  filterable
                  style="width: 100%"
                  :loading="fieldOptionsLoading"
                >
                  <el-option
                    v-for="field in datasetFields"
                    :key="field.name"
                    :label="field.name"
                    :value="field.originName || field.name"
                  />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column
              prop="operator"
              label="运算符"
              width="120"
            >
              <template #default="{ row }">
                <el-select
                  v-model="row.operator"
                  style="width: 100%"
                >
                  <el-option
                    label="大于 (>)"
                    value=">"
                  />
                  <el-option
                    label="小于 (<)"
                    value="<"
                  />
                  <el-option
                    label="大于等于 (>=)"
                    value=">="
                  />
                  <el-option
                    label="小于等于 (<=)"
                    value="<="
                  />
                  <el-option
                    label="等于 (=)"
                    value="="
                  />
                  <el-option
                    label="不等于 (!=)"
                    value="!="
                  />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column
              prop="threshold"
              label="阈值"
              width="130"
            >
              <template #default="{ row }">
                <el-input-number
                  v-model="row.threshold"
                  :min="0"
                  :precision="2"
                  controls-position="right"
                  style="width: 100%"
                />
              </template>
            </el-table-column>
            <el-table-column
              v-if="form.alertType === 'SYSTEM'"
              width="120"
              label="时间窗(分)"
            >
              <template #default="{ row }">
                <el-input-number
                  v-model="row.windowMinutes"
                  :min="1"
                  :max="1440"
                  :precision="0"
                  controls-position="right"
                  style="width: 100%"
                />
              </template>
            </el-table-column>
            <el-table-column
              v-if="form.alertType === 'SYSTEM'"
              width="110"
              label="聚合"
            >
              <template #default="{ row }">
                <el-select
                  v-model="row.aggFunc"
                  style="width: 100%"
                >
                  <el-option
                    label="求和 SUM"
                    value="SUM"
                  />
                  <el-option
                    label="平均 AVG"
                    value="AVG"
                  />
                  <el-option
                    label="最大 MAX"
                    value="MAX"
                  />
                  <el-option
                    label="计数 COUNT"
                    value="COUNT"
                  />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column
              width="110"
              align="center"
              label="配置状态"
            >
              <template #default="{ row }">
                <span
                  class="pill"
                  :class="metricStatus(row).ok ? 'pill--success' : 'pill--danger'"
                >{{ metricStatus(row).label }}</span>
              </template>
            </el-table-column>
            <el-table-column
              width="70"
              align="center"
              label="操作"
            >
              <template #default="{ $index }">
                <el-button
                  link
                  class="is-danger"
                  aria-label="删除指标"
                  @click="removeMetric($index)"
                >
                  <el-icon><Delete /></el-icon>
                </el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-button
            type="primary"
            plain
            class="add-metric-btn"
            @click="addMetric"
          >
            <el-icon><Plus /></el-icon>
            <span>添加指标</span>
          </el-button>
        </el-form-item>
        <el-form-item
          v-if="form.systemPreset !== 1"
          label="执行频率"
          prop="frequencyType"
        >
          <el-select
            v-model="form.frequencyType"
            placeholder="请选择执行频率"
            style="width: 100%"
            @change="handleFrequencyChange"
          >
            <el-option
              label="每 5 分钟"
              value="5m"
            />
            <el-option
              label="每 15 分钟"
              value="15m"
            />
            <el-option
              label="每 30 分钟"
              value="30m"
            />
            <el-option
              label="每 1 小时"
              value="1h"
            />
            <el-option
              label="每天 09:00"
              value="daily9"
            />
            <el-option
              label="每周一 09:00"
              value="weekly1"
            />
            <el-option
              label="自定义 Cron（高级）"
              value="custom"
            />
          </el-select>
          <div class="monitor-form-tip">
            选择频率后系统自动生成执行计划，普通使用无需了解 Cron 表达式
          </div>
        </el-form-item>
        <el-form-item
          v-if="form.systemPreset === 1"
          label="触发方式"
        >
          <el-input
            value="系统事件驱动（消息队列上报自动触发）"
            disabled
          />
        </el-form-item>
        <el-form-item
          v-if="form.frequencyType === 'custom'"
          label="自定义 Cron"
          prop="cronExpression"
        >
          <el-input
            v-model="form.cronExpression"
            placeholder="例如：0 0/5 * * * ?"
            maxlength="50"
            show-word-limit
          />
          <div class="monitor-form-tip">
            高级用户可填写 6 位 Cron 表达式（最长 50 字符）
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="monitor-dialog-footer">
          <el-button @click="closeDialog">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="submitting"
            :disabled="submitting"
            @click="submitForm"
          >
            保存
          </el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="detailVisible"
      class="monitor-dialog"
      title="告警规则详情"
      width="800px"
      top="6vh"
    >
      <div
        v-if="detailData"
        class="monitor-detail-meta"
      >
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">规则名称</span>
          <span class="monitor-detail-meta__value">{{ detailData.name || '-' }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">类型</span>
          <span class="monitor-detail-meta__value">
            <span
              class="pill"
              :class="detailData.alertType === 'SYSTEM' ? 'pill--danger' : 'pill--info'"
            >{{ alertTypeLabel(detailData.alertType) }}</span>
          </span>
        </div>
        <div class="monitor-detail-meta__item monitor-detail-meta__item--wide">
          <span class="monitor-detail-meta__label">任务描述</span>
          <span class="monitor-detail-meta__value">{{ detailData.description || '-' }}</span>
        </div>
        <div class="monitor-detail-meta__item monitor-detail-meta__item--wide">
          <span class="monitor-detail-meta__label">告警方式</span>
          <span class="monitor-detail-meta__value">
            <span
              v-for="method in detailData.alertMethods"
              :key="method"
              class="pill pill--neutral"
            >{{ methodLabel(method) }}</span>
          </span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">告警等级</span>
          <span class="monitor-detail-meta__value">
            <span
              class="pill"
              :class="`pill--${levelTone(detailData.alertLevel)}`"
            >{{ levelLabel(detailData.alertLevel) }}</span>
          </span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">告警位置</span>
          <span class="monitor-detail-meta__value">{{ positionLabel(detailData.alertPosition) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">数据集</span>
          <span class="monitor-detail-meta__value">{{ getDatasetName(detailData) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">Cron 表达式</span>
          <span class="monitor-detail-meta__value">{{ detailData.cronExpression || '-' }}</span>
        </div>
        <div class="monitor-detail-meta__item monitor-detail-meta__item--wide">
          <span class="monitor-detail-meta__label">指标配置</span>
          <span class="monitor-detail-meta__value">
            <span
              v-for="(metric, index) in parseMetricFields(detailData.metricFields)"
              :key="index"
              class="pill pill--success"
            >{{ metricText(metric) }}</span>
            <span v-if="!parseMetricFields(detailData.metricFields).length">-</span>
          </span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">通知次数</span>
          <span class="monitor-detail-meta__value">{{ detailData.notificationCount || 0 }} / {{ detailData.notificationLimit > 0 ? detailData.notificationLimit : '不限' }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">状态</span>
          <span class="monitor-detail-meta__value">
            <span
              class="pill"
              :class="detailData.enabled === 1 ? 'pill--success' : 'pill--neutral'"
            >{{ detailData.enabled === 1 ? '启用' : '禁用' }}</span>
          </span>
        </div>
        <div class="monitor-detail-meta__item monitor-detail-meta__item--wide">
          <span class="monitor-detail-meta__label">通知接收渠道</span>
          <span class="monitor-detail-meta__value">{{ channelNamesOf(detailData) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">最后执行</span>
          <span class="monitor-detail-meta__value">{{ formatTime(detailData.lastRunTime) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">下次执行</span>
          <span class="monitor-detail-meta__value">{{ formatTime(detailData.nextRunTime) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">创建时间</span>
          <span class="monitor-detail-meta__value">{{ formatTime(detailData.createTime) }}</span>
        </div>
        <div class="monitor-detail-meta__item">
          <span class="monitor-detail-meta__label">更新时间</span>
          <span class="monitor-detail-meta__value">{{ formatTime(detailData.updateTime) }}</span>
        </div>
      </div>
      <template #footer>
        <div class="monitor-dialog-footer">
          <el-button @click="detailVisible = false">
            关闭
          </el-button>
          <el-button
            v-if="canEdit"
            type="primary"
            @click="editFromDetail"
          >
            编辑
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '../styles/monitor.css'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Plus, RefreshLeft, Search } from '@element-plus/icons-vue'
import { EmptyState, getUser, hasPermission } from '@web/shared/src'
import {
  createRule,
  deleteRule,
  executeRule,
  fetchAllPages,
  getChannelPage,
  getDatasetFields,
  getDatasetPage,
  getRulePage,
  resetRuleNotificationCount,
  toggleRule,
  updateRule
} from '../api/monitor'
import useMonitorTable from '../composables/useMonitorTable'
import {
  alertTypeLabel,
  formatTime,
  isValidCron,
  levelLabel,
  levelTone,
  methodLabel,
  metricText,
  normalizeRule,
  parseChannelIds,
  parseMetricFields,
  positionLabel
} from '../utils/monitor'

const router = useRouter()
const canAdd = computed(() => hasPermission('monitor:rule:add'))
const canEdit = computed(() => hasPermission('monitor:rule:edit'))
const canDelete = computed(() => hasPermission('monitor:rule:delete'))
const canToggle = computed(() => hasPermission('monitor:rule:toggle'))
const canExecute = computed(() => hasPermission('monitor:rule:execute'))

const { loading, list, total, query, error, load, reset } = useMonitorTable(
  'monitor:rule:query',
  (params, config) => getRulePage(params, config),
  { keyword: '', alertType: null, enabled: null },
  { pageSize: 10 }
)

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

const datasetList = ref([])
const datasetFields = ref([])
const channelList = ref([])
const datasetOptionsLoading = ref(false)
const channelOptionsLoading = ref(false)
const fieldOptionsLoading = ref(false)

const SYSTEM_METRICS = {
  CONNECTION: [
    { key: 'CONNECTION_FAIL', label: '连接失败', unit: 'count' },
    { key: 'CONNECTION_TIMEOUT', label: '连接超时', unit: 'count' },
    { key: 'CONNECTION_BROKEN', label: '连接断开', unit: 'count' },
    { key: 'POOL_EXHAUSTED', label: '连接池耗尽', unit: 'count' }
  ],
  PERFORMANCE: [
    { key: 'QUERY_RESPONSE_TIME', label: '查询响应时间', unit: 'ms', defaultAgg: 'AVG' },
    { key: 'CONN_ACQUIRE_WAIT', label: '连接获取等待时间', unit: 'ms', defaultAgg: 'AVG' },
    { key: 'QUERY_EXEC_TIME', label: '查询执行时间', unit: 'ms', defaultAgg: 'AVG' },
    { key: 'TRANSFER_RATE', label: '数据传输速率', unit: 'MB/s', defaultAgg: 'AVG' }
  ],
  SECURITY: [
    { key: 'AUTH_FAIL', label: '认证失败', unit: 'count' },
    { key: 'PERMISSION_CHANGE', label: '权限变更', unit: 'count' },
    { key: 'ABNORMAL_ACCESS', label: '异常访问', unit: 'count' },
    { key: 'PWD_EXPIRING', label: '密码即将过期', unit: 'count', defaultAgg: 'MAX' }
  ],
  MQ: [{ key: 'DLQ_DEAD_LETTER', label: '日志死信消息', unit: 'count' }]
}

const dialogVisible = ref(false)
const dialogTitle = ref('')
const detailVisible = ref(false)
const detailData = ref(null)
const formRef = ref(null)
const submitting = ref(false)
const toggleLoading = ref('')
const rowAction = ref('')
const typeChanging = ref(false)
const datasetChanging = ref(false)
const snapshot = ref('')

function defaultForm() {
  return {
    id: null,
    name: '',
    description: '',
    alertType: 'DATASET',
    systemPreset: 0,
    alertMethods: ['EMAIL'],
    alertPosition: 'TOP_RIGHT',
    alertLevel: 'MEDIUM',
    datasetId: null,
    datasourceId: null,
    datasetTableName: '',
    execUserId: getUser()?.id || null,
    channelIds: [],
    notificationLimit: 0,
    notificationCount: 0,
    metrics: [],
    frequencyType: '5m',
    cronExpression: '0 */5 * * * ?',
    enabled: 1,
    _previousDatasetId: null
  }
}

const form = reactive(defaultForm())

const hasSiteMethod = computed(
  () => form.alertMethods.includes('SITE_POPUP') || form.alertMethods.includes('SITE_GLOBAL')
)

const execUserLabel = computed(() => {
  const user = getUser() || {}
  const name = user.realName || user.real_name || ''
  const account = user.username || user.account || ''
  if (name && account) return `${name}（${account}）`
  return name || account || '当前登录用户'
})

function validateMetrics(_rule, value, callback) {
  if (!Array.isArray(value) || !value.length) {
    callback(new Error('请至少配置一个指标'))
    return
  }
  const invalidIndex = value.findIndex((metric) => {
    const threshold = metric.threshold
    return (
      !String(metric.metricName || '').trim() ||
      !String(metric.field || '').trim() ||
      !String(metric.operator || '').trim() ||
      threshold === null ||
      threshold === undefined ||
      String(threshold).trim() === ''
    )
  })
  if (invalidIndex >= 0) {
    callback(new Error(`第 ${invalidIndex + 1} 行指标未填写完整`))
    return
  }
  callback()
}

function validateCron(_rule, value, callback) {
  if (form.frequencyType !== 'custom') {
    callback()
    return
  }
  if (!String(value || '').trim()) {
    callback(new Error('请填写自定义 Cron 表达式'))
    return
  }
  if (!isValidCron(value)) {
    callback(new Error('请输入 6 或 7 段 Cron 表达式，例如 0 0/5 * * * ?'))
    return
  }
  callback()
}

const rules = computed(() => ({
  name: [
    { required: true, message: '请输入规则名称', trigger: 'blur' },
    { max: 100, message: '规则名称不能超过 100 个字符', trigger: 'blur' }
  ],
  description: [
    { required: true, message: '请输入任务描述', trigger: 'blur' },
    { max: 500, message: '任务描述不能超过 500 个字符', trigger: 'blur' }
  ],
  alertMethods: [{ required: true, type: 'array', min: 1, message: '请至少选择一种告警方式', trigger: 'change' }],
  alertLevel: [{ required: true, message: '请选择告警等级', trigger: 'change' }],
  datasetId: form.alertType === 'SYSTEM' ? [] : [{ required: true, message: '请选择数据集', trigger: 'change' }],
  metrics: [{ validator: validateMetrics, trigger: 'change' }],
  channelIds: form.alertMethods.includes('EMAIL') || form.systemPreset === 1
    ? [{ required: true, type: 'array', min: 1, message: '请至少选择一个通知接收渠道', trigger: 'change' }]
    : [],
  frequencyType: form.systemPreset === 1 ? [] : [{ required: true, message: '请选择执行频率', trigger: 'change' }],
  cronExpression: [{ validator: validateCron, trigger: 'blur' }]
}))

function metricStatus(metric) {
  const ok = Boolean(
    metric &&
    String(metric.metricName || '').trim() &&
    String(metric.field || '').trim() &&
    String(metric.operator || '').trim() &&
    metric.threshold !== null &&
    metric.threshold !== undefined &&
    String(metric.threshold).trim() !== ''
  )
  return { ok, label: ok ? '正常' : '不正常' }
}

function addMetric() {
  if (form.alertType === 'SYSTEM') {
    const preset = SYSTEM_METRICS.CONNECTION[0]
    form.metrics.push({
      metricName: preset.label,
      field: preset.key,
      operator: '>',
      threshold: 0,
      windowMinutes: 5,
      aggFunc: 'SUM'
    })
    return
  }
  form.metrics.push({ metricName: '', field: '', operator: '>', threshold: 0 })
}

function removeMetric(index) {
  form.metrics.splice(index, 1)
}

function handleSystemMetricChange(row) {
  const all = [
    ...SYSTEM_METRICS.CONNECTION,
    ...SYSTEM_METRICS.PERFORMANCE,
    ...SYSTEM_METRICS.SECURITY,
    ...SYSTEM_METRICS.MQ
  ]
  const hit = all.find((item) => item.key === row.field)
  if (hit) {
    row.metricName = hit.label
    row.aggFunc = hit.defaultAgg || 'SUM'
  }
}

async function handleAlertTypeChange(value) {
  if (typeChanging.value) return
  if (form.metrics.length) {
    try {
      await ElMessageBox.confirm('切换告警类型后，当前指标配置将被重置，是否继续？', '切换类型提示', {
        confirmButtonText: '继续',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      typeChanging.value = true
      form.alertType = value === 'SYSTEM' ? 'DATASET' : 'SYSTEM'
      typeChanging.value = false
      return
    }
  }
  form.metrics = []
  form.datasetId = null
  form.datasourceId = null
  form.datasetTableName = ''
  datasetFields.value = []
}

function handleFrequencyChange(value) {
  if (value === 'custom') return
  const cronMap = {
    '5m': '0 */5 * * * ?',
    '15m': '0 */15 * * * ?',
    '30m': '0 */30 * * * ?',
    '1h': '0 0 * * * ?',
    daily9: '0 0 9 * * ?',
    weekly1: '0 0 9 ? * MON'
  }
  if (cronMap[value]) form.cronExpression = cronMap[value]
}

async function handleDatasetChange(datasetId) {
  const dataset = datasetList.value.find((item) => String(item.id) === String(datasetId))
  if (!dataset || datasetChanging.value) return
  const previous = form._previousDatasetId
  if (previous && String(previous) !== String(datasetId) && form.metrics.length) {
    try {
      await ElMessageBox.confirm('切换数据集后，当前指标配置内容将被重置，是否继续？', '切换数据集提示', {
        confirmButtonText: '继续切换',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      datasetChanging.value = true
      form.datasetId = previous
      datasetChanging.value = false
      return
    }
  }
  form.datasourceId = dataset.datasourceId
  form.datasetTableName = dataset.name
  form.metrics = []
  form._previousDatasetId = datasetId
  fieldOptionsLoading.value = true
  try {
    const res = await getDatasetFields(datasetId)
    datasetFields.value = res?.data || []
  } catch {
    datasetFields.value = []
    ElMessage.warning('数据集字段加载失败，请稍后重试')
  } finally {
    fieldOptionsLoading.value = false
  }
}

function getDatasetName(row) {
  if (!row) return '-'
  if (row.datasetName) return row.datasetName
  if (row.datasetTableName) return row.datasetTableName
  const dataset = datasetList.value.find((item) => String(item.id) === String(row.datasetId))
  return dataset?.name || '-'
}

function formatChannelLabel(channel) {
  const typeMap = { EMAIL: '邮件', SMS: '短信', DINGTALK: '钉钉', WECHAT: '企业微信', SYSTEM_MESSAGE: '系统消息' }
  const priority = Number(channel.priority)
  const priorityText = Number.isFinite(priority) ? `，优先级${priority}（${priority === 0 ? '高' : '低'}）` : ''
  return `${channel.name}（${typeMap[channel.type] || channel.type}${priorityText}）`
}

function channelNamesOf(row) {
  const ids = parseChannelIds(row.channelIds)
  if (!ids.length) return '-'
  return ids.map((id) => channelList.value.find((item) => String(item.id) === String(id))?.name || `渠道${id}`).join('、')
}

function isDirty() {
  return dialogVisible.value && JSON.stringify(form) !== snapshot.value
}

async function confirmDiscard() {
  await ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

async function handleDialogClose(done) {
  if (!isDirty()) {
    done()
    return
  }
  try {
    await confirmDiscard()
    done()
  } catch {
    /* 保持弹窗 */
  }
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
  Object.assign(form, defaultForm())
  snapshot.value = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  Object.assign(form, defaultForm())
  dialogTitle.value = '新建监控规则'
  dialogVisible.value = true
  nextTick(() => {
    snapshot.value = JSON.stringify(form)
    formRef.value?.clearValidate()
  })
}

function openEdit(row) {
  const data = normalizeRule(row)
  Object.assign(form, {
    ...defaultForm(),
    id: data.id,
    name: data.name || '',
    description: data.description || '',
    alertType: data.alertType,
    systemPreset: data.systemPreset,
    alertMethods: data.alertMethods,
    alertPosition: data.alertPosition || 'TOP_RIGHT',
    alertLevel: data.alertLevel,
    datasetId: data.datasetId || null,
    datasourceId: data.datasourceId || null,
    datasetTableName: data.datasetTableName || '',
    execUserId: data.execUserId || getUser()?.id || null,
    channelIds: data.channelIds,
    notificationLimit: data.notificationLimit,
    notificationCount: data.notificationCount,
    metrics: (Array.isArray(data.metrics) ? data.metrics : parseMetricFields(data.metricFields)).map((metric) => ({
      ...metric,
      metricName: metric.metricName || metric.field || '',
      field: metric.field || ''
    })),
    frequencyType: data.frequencyType || 'custom',
    cronExpression: data.cronExpression || '0 */5 * * * ?',
    enabled: data.enabled
  })
  form._previousDatasetId = data.datasetId || null
  if (form.datasetId) handleDatasetFields(form.datasetId)
  dialogTitle.value = '编辑监控规则'
  dialogVisible.value = true
  nextTick(() => {
    snapshot.value = JSON.stringify(form)
    formRef.value?.clearValidate()
  })
}

async function handleDatasetFields(datasetId) {
  fieldOptionsLoading.value = true
  try {
    const res = await getDatasetFields(datasetId)
    datasetFields.value = res?.data || []
  } catch {
    datasetFields.value = []
  } finally {
    fieldOptionsLoading.value = false
  }
}

function openDetail(row) {
  detailData.value = normalizeRule(row)
  detailVisible.value = true
}

function editFromDetail() {
  const row = detailData.value
  detailVisible.value = false
  if (row) openEdit(row)
}

function openRecords(row) {
  router.push({ path: '/monitor/log', query: { ruleId: String(row.id), ruleName: row.name || '' } })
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
      ...form,
      name: form.name.trim(),
      description: form.description.trim(),
      enabled: Number(form.enabled) === 0 ? 0 : 1,
      channelIds: JSON.stringify((form.channelIds || []).map(String)),
      metricFields: JSON.stringify(form.metrics || []),
      alertMethods: JSON.stringify(form.alertMethods || []),
      alertPosition: hasSiteMethod.value ? form.alertPosition || 'TOP_RIGHT' : null,
      alertType: form.alertType || 'DATASET',
      alertLevel: form.alertLevel || 'MEDIUM',
      execUserId: form.execUserId || getUser()?.id || null
    }
    delete payload._previousDatasetId
    const res = form.id ? await updateRule(form.id, payload) : await createRule(payload)
    ElMessage.success(res?.message || (form.id ? '更新成功' : '创建成功'))
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    await load()
  } catch {
    /* 请求层已提示，保留表单内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

async function handleToggleEnabled(row, value) {
  if (toggleLoading.value) return
  toggleLoading.value = row.id
  try {
    // ToggleRequest.enabled 为 Boolean
    await toggleRule(row.id, Boolean(value))
    ElMessage.success('状态已更新')
  } catch {
    row.enabled = Number(value) === 1 ? 0 : 1
  } finally {
    toggleLoading.value = ''
  }
}

async function handleExecuteNow(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm(`确定要立即执行规则“${row.name}”吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'info'
    })
  } catch {
    return
  }
  rowAction.value = `exec:${row.id}`
  try {
    await executeRule(row.id)
    ElMessage.success('规则已执行，通知历史已生成')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function handleResetCount(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm(`确定重置规则“${row.name}”的通知统计次数吗？`, '重置确认', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  rowAction.value = `reset:${row.id}`
  try {
    await resetRuleNotificationCount(row.id)
    ElMessage.success('通知统计次数已重置')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function handleDelete(row) {
  if (rowAction.value) return
  try {
    await ElMessageBox.confirm(
      `删除后规则“${row.name}”的调度与通知配置将不可恢复，历史告警记录保留。`,
      '删除监控规则？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  rowAction.value = `del:${row.id}`
  try {
    await deleteRule(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 请求层已提示 */
  } finally {
    rowAction.value = ''
  }
}

async function loadDatasets() {
  datasetOptionsLoading.value = true
  try {
    const { records } = await fetchAllPages(getDatasetPage)
    datasetList.value = records
  } catch {
    datasetList.value = []
  } finally {
    datasetOptionsLoading.value = false
  }
}

async function loadChannels() {
  channelOptionsLoading.value = true
  try {
    const { records } = await fetchAllPages(getChannelPage)
    channelList.value = records.filter((item) => {
      if (!(item.enabled === 1 || item.enabled === true)) return false
      if (item.type === 'SYSTEM_MESSAGE') return true
      if (item.type !== 'EMAIL') return false
      const config = typeof item.config === 'string' ? JSON.parse(item.config || '{}') : item.config || {}
      return config.channelRole === 'RECEIVE' || Array.isArray(config.toEmails) || config.toEmail || item.emails
    })
  } catch {
    channelList.value = []
  } finally {
    channelOptionsLoading.value = false
  }
}

onMounted(() => {
  loadDatasets()
  loadChannels()
})
</script>

<style scoped>
.metrics-table {
  width: 100%;
  margin-bottom: 10px;
}

.metrics-table :deep(.el-input__wrapper),
.metrics-table :deep(.el-select__wrapper) {
  min-height: 30px;
}

.add-metric-btn {
  width: 100%;
  border-style: dashed;
}

.add-metric-btn .el-icon {
  margin-right: 4px;
}

.monitor-detail-meta__value .pill + .pill {
  margin-left: 4px;
}

@media (width <= 900px) {
  .metrics-table :deep(.cell) {
    padding: 0 4px;
  }
}
</style>
