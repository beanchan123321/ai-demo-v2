<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2486 忽略异常补注释、S3358 嵌套三元提取、S7770 map(String)、S7784 structuredClone（语义不变）；S2486 catch 内 console.warn 实际处理异常（含确认链 catch，cancel/close 不误报）-->
<!--//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩（行级 loading/禁用互斥，未改业务逻辑）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新建/编辑弹窗、启停/重置/删除/立即执行补 ensurePermission 守卫（无权限不允许打开弹窗）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 规则名称maxlength100/cron maxlength50对齐DDL、metrics补type:array防空数组绕过-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination；新建规则移入表格工具栏） -->
<template>
  <div class="monitor-rule-container tm-page">
    <!-- 搜索栏 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：搜索内容包含名称、描述、类型）-->
        <el-form-item label="关键字">
          <el-input v-model="queryForm.keyword" placeholder="名称 / 描述" clearable style="width: 220px" />
        </el-form-item>

        <el-form-item label="类型">
          <el-select v-model="queryForm.alertType" placeholder="全部" clearable style="width: 150px">
            <el-option label="自定义数据集指标" value="DATASET" />
            <el-option label="系统预置告警" value="SYSTEM" />
          </el-select>
        </el-form-item>

        <el-form-item label="状态">
          <el-select v-model="queryForm.enabled" placeholder="全部" clearable style="width: 120px">
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 数据表格 -->
    <el-card shadow="never" class="table-card tm-card">
      <div class="toolbar">
        <el-button type="primary" :icon="Plus" @click="handleCreate" v-if="hasPermission('monitor:rule:add')"
          >新建规则</el-button>
      </div>
      <el-table :data="ruleList" class="tm-table" v-loading="loading">
        <el-table-column prop="name" label="规则名称" min-width="130" show-overflow-tooltip />

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：列表展示规则描述与类型）-->
        <el-table-column prop="description" label="规则描述" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>

        <!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 类型列加宽（120→160）：系统预置告警+预置标记同行展示时原宽度换行-->
        <el-table-column label="类型" width="160" align="center">
          <template #default="{ row }">
            <el-tag :type="row.alertType === 'SYSTEM' ? 'danger' : 'primary'" size="small">
              {{ alertTypeLabel(row.alertType) }}
            </el-tag>
            <!--AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统预置规则标记：可配置不可删除）-->
            <el-tag v-if="row.systemPreset === 1" type="warning" size="small" effect="plain" style="margin-left: 4px"
              >预置</el-tag
            >
          </template>
        </el-table-column>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警等级列）-->
        <el-table-column label="等级" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="levelTag(row.alertLevel)" size="small">{{ levelLabel(row.alertLevel) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="数据集" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag size="small" type="primary">{{ getDatasetName(row) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="指标配置" min-width="240">
          <template #default="{ row }">
            <div v-if="row.metricFields">
              <el-tag
                v-for="(metric, idx) in parseMetricFields(row.metricFields)"
                :key="idx"
                size="small"
                class="metric-tag"
              >
                {{
                  typeof metric === 'string'
                    ? metric
                    : `${metric.metricName || metric.field || '-'} ${metric.operator || ''} ${metric.threshold ?? ''}`
                }}
              </el-tag>
            </div>
            <span v-else>-</span>
          </template>
        </el-table-column>

        <el-table-column prop="cronExpression" label="Cron 表达式" min-width="150" show-overflow-tooltip />

        <el-table-column label="通知次数" width="130" align="center">
          <template #default="{ row }">
            <span
              >{{ row.notificationCount || 0 }} / {{ row.notificationLimit > 0 ? row.notificationLimit : '不限' }}</span
            >
          </template>
        </el-table-column>

        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              v-if="hasPermission('monitor:rule:toggle')"
              v-model="row.enabled"
              :active-value="1"
              :inactive-value="0"
              :loading="toggleLoading === row.id"
              @change="handleToggleEnabled(row)"
            />
          </template>
        </el-table-column>

        <el-table-column label="最后执行" width="160">
          <template #default="{ row }">
            <el-tag :type="row.lastRunTime ? 'info' : 'warning'" size="small">{{ formatTime(row.lastRunTime) }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="440" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <!--PRG-08 行级操作反馈：动作按钮自带行级转圈，任一操作进行中时同组其他按钮禁用 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
            <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：告警规则详情查看入口）-->
            <el-button link :disabled="!!rowAction" @click="handleViewDetail(row)">详情</el-button>
            <el-button link :disabled="!!rowAction" @click="handleEdit(row)" v-if="hasPermission('monitor:rule:edit')"
              >编辑</el-button>
            <el-button
              link
              :loading="rowAction === 'exec:' + row.id"
              :disabled="!!rowAction && rowAction !== 'exec:' + row.id"
              @click="handleExecuteNow(row)"
              v-if="hasPermission('monitor:rule:execute')"
              >立即执行</el-button>
            <el-button link :disabled="!!rowAction" @click="handleViewRecords(row)">执行记录</el-button>
            <el-button
              link
              :loading="rowAction === 'resetNtf:' + row.id"
              :disabled="!!rowAction && rowAction !== 'resetNtf:' + row.id"
              @click="handleResetNotificationCount(row)"
              v-if="hasPermission('monitor:rule:edit')"
              >重置通知次数</el-button>
            <!--AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统预置规则不可删除，只能编辑/停用）-->
            <el-button
              link
              type="danger"
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('monitor:rule:delete') && row.systemPreset !== 1"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
      <div class="pagination-container tm-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <!-- 新建/编辑对话框 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="700px" @close="resetForm">
      <el-form @submit.prevent ref="formRef" :model="form" :rules="rules" label-width="130px">
        <el-form-item label="规则名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入规则名称" maxlength="100" show-word-limit />
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9 基础信息：任务描述必填）-->
        <el-form-item label="任务描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="请输入任务描述"
          />
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9 基础信息：告警方式必填，站内通知+邮箱通知）-->
        <el-form-item label="告警方式" prop="alertMethods">
          <el-checkbox-group v-model="form.alertMethods">
            <el-checkbox value="SITE_POPUP">站内弹窗通知</el-checkbox>
            <el-checkbox value="SITE_GLOBAL">站内全局提示</el-checkbox>
            <el-checkbox value="EMAIL">邮箱通知</el-checkbox>
          </el-checkbox-group>
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警等级：一般/重要/紧急，通知内容与告警事件携带）-->
        <el-form-item label="告警等级" prop="alertLevel">
          <el-radio-group v-model="form.alertLevel">
            <el-radio value="LOW">一般</el-radio>
            <el-radio value="MEDIUM">重要</el-radio>
            <el-radio value="HIGH">紧急</el-radio>
          </el-radio-group>
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：告警类型——自定义数据集指标 / 系统预置告警）-->
        <!--AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统预置规则锁定类型）-->
        <el-form-item label="告警类型" prop="alertType">
          <el-select
            v-model="form.alertType"
            style="width: 100%"
            :disabled="form.systemPreset === 1"
            @change="handleAlertTypeChange"
          >
            <el-option label="自定义数据集指标" value="DATASET" />
            <el-option label="系统预置告警" value="SYSTEM" />
          </el-select>
          <div v-if="form.systemPreset === 1" class="form-tip">
            系统预置规则：不允许修改类型或删除，可调整等级/方式/渠道/启停。
          </div>
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：告警位置，选择站内通知时展示）-->
        <el-form-item v-if="hasSiteMethod" label="告警位置" prop="alertPosition">
          <el-select v-model="form.alertPosition" style="width: 100%">
            <el-option label="顶部提示条" value="TOP" />
            <el-option label="右上角弹窗" value="TOP_RIGHT" />
            <el-option label="右下角弹窗" value="BOTTOM_RIGHT" />
            <el-option label="居中弹窗" value="CENTER" />
          </el-select>
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（系统类告警不需要选择数据集）-->
        <el-form-item v-if="form.alertType !== 'SYSTEM'" label="数据集" prop="datasetId">
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集下拉 loading）-->
          <el-select
            v-model="form.datasetId"
            filterable
            placeholder="请选择数据仓库数据集"
            style="width: 100%"
            :loading="datasetOptionsLoading"
            @change="handleDatasetChange"
          >
            <el-option v-for="dataset in datasetList" :key="dataset.id" :label="dataset.name" :value="dataset.id" />
          </el-select>
        </el-form-item>

        <!--AI-GEN:2026-10-22 [NEW] by [GLM] CHB（执行身份：数据集 SQL 按该用户的部门范围取数）-->
        <el-form-item v-if="form.alertType !== 'SYSTEM'" label="执行身份">
          <el-input :model-value="execUserLabel" disabled />
          <div class="form-tip">
            定时执行时以该身份取数，数据集中的「当前用户 / 本部门 / 本部门及下级部门」参数均按此解析
          </div>
        </el-form-item>

        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（勾选邮箱通知时才需要绑定接收渠道）-->
        <!--AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统预置规则也绑定渠道：系统消息渠道定向通知接收人）-->
        <el-form-item
          v-if="form.alertMethods.includes('EMAIL') || form.systemPreset === 1"
          label="通知接收渠道"
          prop="channelIds"
        >
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（通知渠道下拉 loading）-->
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
          <div class="form-tip">
            规则只绑定接收渠道；邮件统一使用“发送渠道”的 SMTP 配置；系统消息渠道把告警定向发给渠道里配置的接收人。
          </div>
        </el-form-item>

        <el-form-item label="通知总次数" prop="notificationLimit">
          <el-input-number v-model="form.notificationLimit" :min="0" :precision="0" />
          <span class="form-tip inline-tip">0 表示不限制；达到次数后不再通知</span>
        </el-form-item>

        <el-form-item label="指标配置" prop="metrics">
          <el-table :data="form.metrics" max-height="220" border>
            <el-table-column prop="metricName" label="指标名称" min-width="110" show-overflow-tooltip>
              <template #default="{ row }">
                <!--修复：系统类告警的指标名称由预置项自动带出，占位符不应显示"订单总量"-->
                <el-input
                  v-model="row.metricName"
                  :disabled="form.alertType === 'SYSTEM'"
                  :placeholder="form.alertType === 'SYSTEM' ? '' : '订单总量'"
                />
              </template>
            </el-table-column>

            <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（系统类告警：预置三大类 12 项指标键下拉）-->
            <el-table-column v-if="form.alertType === 'SYSTEM'" prop="field" label="预置告警项" min-width="200">
              <template #default="{ row }">
                <el-select
                  v-model="row.field"
                  placeholder="请选择系统告警指标"
                  style="width: 100%"
                  @change="handleSystemMetricChange(row)"
                >
                  <el-option-group label="连接状态">
                    <el-option v-for="m in SYSTEM_METRICS.CONNECTION" :key="m.key" :label="m.label" :value="m.key" />
                  </el-option-group>
                  <el-option-group label="性能指标">
                    <el-option v-for="m in SYSTEM_METRICS.PERFORMANCE" :key="m.key" :label="m.label" :value="m.key" />
                  </el-option-group>
                  <el-option-group label="安全与权限">
                    <el-option v-for="m in SYSTEM_METRICS.SECURITY" :key="m.key" :label="m.label" :value="m.key" />
                  </el-option-group>
                  <!--AI-GEN:2026-10-27 [NEW] by [GLM] CHB（MQ 消息类预置告警项）-->
                  <el-option-group label="消息队列">
                    <el-option v-for="m in SYSTEM_METRICS.MQ" :key="m.key" :label="m.label" :value="m.key" />
                  </el-option-group>
                </el-select>
              </template>
            </el-table-column>

            <el-table-column v-if="form.alertType !== 'SYSTEM'" prop="field" label="指标字段" min-width="160">
              <template #default="{ row }">
                <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（指标字段下拉 loading）-->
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

            <el-table-column prop="operator" label="运算符" width="120">
              <template #default="{ row }">
                <el-select v-model="row.operator" style="width: 100%">
                  <el-option label="大于 (>)" value=">" />
                  <el-option label="小于 (<)" value="<" />
                  <el-option label="大于等于 (>=)" value=">=" />
                  <el-option label="小于等于 (<=)" value="<=" />
                  <el-option label="等于 (=)" value="=" />
                  <el-option label="不等于 (!=)" value="!=" />
                </el-select>
              </template>
            </el-table-column>

            <!--修复：加宽列并改用右侧控制按钮，避免数值被加减号遮挡-->
            <el-table-column prop="threshold" label="阈值" width="130">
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

            <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（系统类告警：时间窗与聚合方式，表头带使用说明）-->
            <el-table-column v-if="form.alertType === 'SYSTEM'" width="130">
              <template #header>
                <span class="header-with-tip">
                  时间窗(分)
                  <el-tooltip placement="top" effect="dark">
                    <template #content>
                      统计最近 N 分钟内的指标记录。系统指标按周期采集（连接类每5分钟一条，性能类随查询产生），<br />
                      评估时只看时间窗内的样本，配合"聚合"压缩成一个数值再和阈值比较。<br />
                      窗口越小告警越灵敏但容易被单次抖动误报；越大越平滑但告警延迟越高。建议 ≥ 采集间隔（5分钟）。
                    </template>
                    <el-icon class="header-tip-icon"><QuestionFilled /></el-icon>
                  </el-tooltip>
                </span>
              </template>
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

            <el-table-column v-if="form.alertType === 'SYSTEM'" width="110">
              <template #header>
                <span class="header-with-tip">
                  聚合
                  <el-tooltip placement="top" effect="dark">
                    <template #content>
                      把时间窗内的多条指标记录压缩成一个数再和阈值比较：<br />
                      SUM=累计总量（连接失败/超时等计数类常用）；<br />
                      AVG=平均值（查询耗时等性能类常用）；<br />
                      MAX=最大值（密码过期等瞬时快照类）；COUNT=样本条数。<br />
                      选择预置告警项时会自动带出推荐的聚合方式，一般无需手动修改。
                    </template>
                    <el-icon class="header-tip-icon"><QuestionFilled /></el-icon>
                  </el-tooltip>
                </span>
              </template>
              <template #default="{ row }">
                <el-select v-model="row.aggFunc" style="width: 100%">
                  <el-option label="求和 SUM" value="SUM" />
                  <el-option label="平均 AVG" value="AVG" />
                  <el-option label="最大 MAX" value="MAX" />
                  <el-option label="计数 COUNT" value="COUNT" />
                </el-select>
              </template>
            </el-table-column>

            <el-table-column width="120" align="center">
              <template #header>
                <span class="header-with-tip">
                  配置状态
                  <el-tooltip placement="top" effect="dark">
                    <template #content>
                      实时检查该行指标是否填写完整（指标名称、字段/预置告警项、运算符、阈值）。<br />
                      显示"不正常"表示有缺项：该条件提交后评估时会被跳过，不影响其他条件。<br />
                      保存前建议确认所有行均为"正常"。
                    </template>
                    <el-icon class="header-tip-icon"><QuestionFilled /></el-icon>
                  </el-tooltip>
                </span>
              </template>
              <template #default="{ row }">
                <el-tag :type="getMetricStatus(row).type" size="small">
                  <el-icon v-if="getMetricStatus(row).ok"><CircleCheck /></el-icon>
                  <el-icon v-else><Warning /></el-icon>
                  {{ getMetricStatus(row).label }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="90" align="center">
              <template #default="{ $index }">
                <el-button link type="danger" size="small" @click="removeMetric($index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-button type="dashed" class="add-metric-btn" @click="addMetric">
            <el-icon><Plus /></el-icon> 添加指标
          </el-button>
        </el-form-item>

        <!--AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统预置规则事件驱动，无执行频率）-->
        <el-form-item v-if="form.systemPreset !== 1" label="执行频率" prop="frequencyType">
          <el-select
            v-model="form.frequencyType"
            placeholder="请选择执行频率"
            style="width: 100%"
            @change="handleFrequencyChange"
          >
            <el-option label="每 5 分钟" value="5m" />
            <el-option label="每 15 分钟" value="15m" />
            <el-option label="每 30 分钟" value="30m" />
            <el-option label="每 1 小时" value="1h" />
            <el-option label="每天 09:00" value="daily9" />
            <el-option label="每周一 09:00" value="weekly1" />
            <el-option label="自定义 Cron（高级）" value="custom" />
          </el-select>
          <div class="form-tip">选择频率后系统自动生成执行计划，普通使用无需了解 Cron 表达式</div>
        </el-form-item>
        <el-form-item v-if="form.systemPreset === 1" label="触发方式">
          <el-input value="系统事件驱动（消息队列上报自动触发）" disabled />
        </el-form-item>

        <el-form-item v-if="form.frequencyType === 'custom'" label="自定义 Cron" prop="cronExpression">
          <el-input v-model="form.cronExpression" placeholder="例如：0 0/5 * * * ?" maxlength="50" show-word-limit />
          <div class="form-tip">高级用户可填写 6 位 Cron 表达式（最长 50 字符）</div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9：告警规则详情查看弹窗）-->
    <el-dialog v-model="detailVisible" title="告警规则详情" width="760px">
      <el-descriptions v-if="detailData" :column="2" border>
        <el-descriptions-item label="规则名称">{{ detailData.name }}</el-descriptions-item>
        <el-descriptions-item label="类型">
          <el-tag :type="detailData.alertType === 'SYSTEM' ? 'danger' : 'primary'" size="small">{{
            alertTypeLabel(detailData.alertType)
          }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="任务描述" :span="2">{{ detailData.description || '-' }}</el-descriptions-item>
        <el-descriptions-item label="告警方式" :span="2">
          <el-tag v-for="m in parseAlertMethods(detailData.alertMethods)" :key="m" size="small" class="metric-tag">{{
            methodLabel(m)
          }}</el-tag>
        </el-descriptions-item>
        <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（详情展示告警等级）-->
        <el-descriptions-item label="告警等级">
          <el-tag :type="levelTag(detailData.alertLevel)" size="small">{{ levelLabel(detailData.alertLevel) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="告警位置">{{ positionLabel(detailData.alertPosition) }}</el-descriptions-item>
        <el-descriptions-item label="数据集">{{ getDatasetName(detailData) }}</el-descriptions-item>
        <el-descriptions-item label="指标配置" :span="2">
          <el-tag
            v-for="(metric, idx) in parseMetricFields(detailData.metricFields)"
            :key="idx"
            size="small"
            class="metric-tag"
          >
            {{
              typeof metric === 'string'
                ? metric
                : `${metric.metricName || metric.field || '-'} ${metric.operator || ''} ${metric.threshold ?? ''}`
            }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="Cron 表达式">{{ detailData.cronExpression }}</el-descriptions-item>
        <el-descriptions-item label="通知次数"
          >{{ detailData.notificationCount || 0 }} /
          {{ detailData.notificationLimit > 0 ? detailData.notificationLimit : '不限' }}</el-descriptions-item
        >
        <el-descriptions-item label="状态">
          <el-tag :type="detailData.enabled === 1 ? 'success' : 'info'" size="small">{{
            detailData.enabled === 1 ? '启用' : '禁用'
          }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="通知接收渠道">
          <span v-if="parseChannelIds(detailData.channelIds).length">
            {{
              parseChannelIds(detailData.channelIds)
                .map(id => channelNameOf(id))
                .join('、')
            }}
          </span>
          <span v-else>-</span>
        </el-descriptions-item>
        <el-descriptions-item label="最后执行">{{ formatTime(detailData.lastRunTime) }}</el-descriptions-item>
        <el-descriptions-item label="下次执行">{{ formatTime(detailData.nextRunTime) }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ formatTime(detailData.createTime) }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ formatTime(detailData.updateTime) }}</el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button
          type="primary"
          @click="
            handleEdit(detailData);
            detailVisible = false;
          "
          v-if="hasPermission('monitor:rule:edit')"
          >编辑</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, Delete, CircleCheck, Warning, QuestionFilled, Search, RefreshLeft } from '@element-plus/icons-vue';
import {
  getRulePage,
  createRule,
  updateRule,
  deleteRule,
  toggleRule,
  executeRule,
  resetRuleNotificationCount,
  getChannelPage
} from '@/api/monitor/index.js';
import { getDatasetPage, getDatasetFields } from '@/api/warehouse';
import { fetchAllPages } from '@/utils/fetchAllPages';
import { useUserStore } from '@/store/user';
import { hasPermission, ensurePermission } from '@/utils/permission';

const router = useRouter();
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（规则执行用户：数据集 SQL 的系统参数依赖用户上下文）
const userStore = useUserStore();
const ruleList = ref([]);
const loading = ref(false);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮 //@AI-GEN:2026-11-17 [NEW] by [GLM] CHB
const rowAction = ref('');
// PRG-08 启停 el-switch 行级转圈 //@AI-GEN:2026-11-17 [NEW] by [GLM] CHB
const toggleLoading = ref('');

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（keyword 匹配名称/描述，alertType 按类型过滤）
const queryForm = reactive({
  keyword: '',
  alertType: null,
  enabled: null
});

// 数据仓库数据集列表，与 BI 模块使用同一数据集接口
const datasetList = ref([]);
const datasetFields = ref([]);
const channelList = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集/通知渠道/指标字段下拉各自局部 loading）
const datasetOptionsLoading = ref(false);
const channelOptionsLoading = ref(false);
const fieldOptionsLoading = ref(false);

const dialogVisible = ref(false);
const dialogTitle = ref('');
const formRef = ref(null);
const submitLoading = ref(false);

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（详情弹窗状态）
const detailVisible = ref(false);
const detailData = ref(null);

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9 预置三大类系统告警字典）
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
  //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（MQ 消息类：DLQ 死信由 admin-log 上报，按预置规则路由）
  MQ: [{ key: 'DLQ_DEAD_LETTER', label: '日志死信消息', unit: 'count' }]
};

// 选择系统预置告警项时自动带出指标名与默认聚合
function handleSystemMetricChange(row) {
  const all = [
    ...SYSTEM_METRICS.CONNECTION,
    ...SYSTEM_METRICS.PERFORMANCE,
    ...SYSTEM_METRICS.SECURITY,
    ...SYSTEM_METRICS.MQ
  ];
  const hit = all.find(m => m.key === row.field);
  if (hit) {
    row.metricName = hit.label;
    row.aggFunc = hit.defaultAgg || 'SUM';
  }
}

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（切换告警类型时清空指标配置避免字段口径混用）
async function handleAlertTypeChange() {
  if (form.metrics.length > 0) {
    try {
      await ElMessageBox.confirm('切换告警类型后，当前指标配置将被重置，是否继续？', '切换类型提示', {
        confirmButtonText: '继续',
        cancelButtonText: '取消',
        type: 'warning'
      });
    } catch {
      form.alertType = form.alertType === 'SYSTEM' ? 'DATASET' : 'SYSTEM';
      return;
    }
  }
  form.metrics = [];
  //@AI-GEN:2026-10-22 [FIX] by [Bolt]（切换类型必须同步清空数据集绑定：
  // 原实现只清指标，切到「系统预置告警」后 form.datasetId 仍带旧值提交，库里解绑不掉）
  form.datasetId = null;
  form.datasourceId = null;
  form.datasetTableName = '';
  form._previousDatasetId = null;
  datasetFields.value = [];
}

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 description/alertMethods/alertPosition 表单字段）
const form = reactive({
  id: null,
  name: '',
  //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统预置规则标志：编辑时锁定类型/禁删）
  systemPreset: 0,
  description: '',
  alertMethods: ['EMAIL'],
  alertPosition: 'TOP_RIGHT',
  alertLevel: 'MEDIUM',
  datasetId: null,
  datasourceId: null,
  datasetTableName: '',
  execUserId: null,
  channelIds: [],
  notificationLimit: 0,
  notificationCount: 0,
  metricFields: [],
  metrics: [],
  _previousDatasetId: null,
  _datasetChanging: false,
  cronExpression: '0 0/5 * * * ?',
  frequencyType: '5m',
  enabled: 1
});

//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（执行身份展示：定时任务以该用户的数据范围取数）
const execUserLabel = computed(() => {
  const info = userStore.userInfo || {};
  const name = info.realName || info.real_name || '';
  const account = info.username || info.account || '';
  if (name && account) return `${name}（${account}）`;
  return name || account || (form.execUserId ? String(form.execUserId) : '当前登录用户');
});

// 勾选了任一站内通知方式时展示告警位置
const hasSiteMethod = computed(
  () => form.alertMethods.includes('SITE_POPUP') || form.alertMethods.includes('SITE_GLOBAL')
);

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新字段校验：任务描述/告警方式必填；数据集仅数据集类必填）
const rules = computed(() => ({
  name: [
    { required: true, message: '请输入规则名称', trigger: 'blur' },
    { max: 100, message: '规则名称不能超过 100 个字符（数据库 varchar(100)）', trigger: 'blur' }
  ],
  description: [{ required: true, message: '请输入任务描述', trigger: 'blur' }],
  alertMethods: [{ required: true, type: 'array', min: 1, message: '请至少选择一种告警方式', trigger: 'change' }],
  alertLevel: [{ required: true, message: '请选择告警等级', trigger: 'change' }], //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
  datasetId: form.alertType === 'SYSTEM' ? [] : [{ required: true, message: '请选择数据集', trigger: 'change' }],
  metrics: [{ required: true, type: 'array', min: 1, message: '请至少配置一个指标', trigger: 'change' }], //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 补type:array（原空数组可绕过required）
  //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（系统预置规则事件驱动，执行频率不参与校验）
  frequencyType: form.systemPreset === 1 ? [] : [{ required: true, message: '请选择执行频率', trigger: 'change' }],
  cronExpression:
    form.systemPreset === 1
      ? []
      : [
          { required: true, message: '请填写自定义 Cron 表达式', trigger: 'blur' },
          { max: 50, message: 'Cron 表达式不能超过 50 个字符（数据库 varchar(50)）', trigger: 'blur' }
        ]
}));

async function loadRules() {
  loading.value = true;
  try {
    const res = await getRulePage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      ...queryForm
    });
    ruleList.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (error) {
    console.warn('[RuleList] 规则列表加载失败', error);
    // 列表加载失败仅向用户提示（request 拦截器已输出错误详情），无需中断页面
    ElMessage.error('获取规则列表失败');
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageNum.value = 1;
  loadRules();
}

function handleReset() {
  //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（keyword/alertType 重置）
  queryForm.keyword = '';
  queryForm.alertType = null;
  queryForm.enabled = null;
  handleSearch();
}

function handleCreate() {
  if (!ensurePermission('monitor:rule:add')) return;
  dialogTitle.value = '新建监控规则';
  resetForm();
  dialogVisible.value = true;
}

function handleEdit(row) {
  if (!ensurePermission('monitor:rule:edit')) return;
  dialogTitle.value = '编辑监控规则';
  Object.assign(form, structuredClone(row));
  //@AI-GEN:2026-10-22 [FIX] by [Bolt]（编辑回填只允许按 datasetId 精确匹配）
  // 原实现用 datasourceId / datasetTableName 兜底，find 会命中同数据源下排在前面的数据集，
  // 把 form.datasetId 改写成另一个数据集，保存后引用关系跑偏。
  const selectedDataset = datasetList.value.find(item => String(item.id) === String(row.datasetId));
  if (selectedDataset) {
    form.datasetId = selectedDataset.id;
    form.datasourceId = selectedDataset.datasourceId;
    //@AI-GEN:2026-10-22 [CHG] by [GLM] CHB（dataset_table_name 保存数据集名称，取数以 datasetId 为准）
    form.datasetTableName = selectedDataset.name;
  } else if (row.datasetId) {
    // 数据集已删除或不在当前列表：保留原 ID，不猜测替换，由用户重新选择
    form.datasetId = row.datasetId;
    form.datasetTableName = row.datasetTableName || '';
    ElMessage.warning('原数据集不在可选列表中（可能已删除），请重新选择数据集后再保存');
  }
  // 执行用户缺省为当前登录用户
  form.execUserId = row.execUserId || userStore.userInfo?.id || null;
  try {
    const rawChannelIds = parseChannelIds(row.channelIds);
    form.channelIds = rawChannelIds.map(String);
  } catch {
    form.channelIds = [];
  }
  //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（编辑回填：告警方式数组/位置/描述/等级；旧数据等级为空按重要兜底）
  form.alertMethods = parseAlertMethods(row.alertMethods);
  form.alertPosition = row.alertPosition || 'TOP_RIGHT';
  form.description = row.description || '';
  form.alertLevel = row.alertLevel || 'MEDIUM';
  form._previousDatasetId = form.datasetId;

  if (row.metricFields) {
    try {
      const parsed = JSON.parse(row.metricFields);
      // 如果是对象数组，保持原样；如果是字符串数组，转换为对象
      if (Array.isArray(parsed)) {
        if (parsed.length > 0 && typeof parsed[0] === 'string') {
          form.metrics = parsed.map(m => ({ metricName: m, operator: '=', threshold: '' }));
        } else {
          form.metrics = parsed;
        }
      }
    } catch (e) {
      console.error('Parse error:', e);
      form.metrics = [];
    }
  } else {
    form.metrics = [];
  }

  dialogVisible.value = true;
}

async function handleResetNotificationCount(row) {
  if (!ensurePermission('monitor:rule:edit')) return;
  try {
    await ElMessageBox.confirm(`确定重置规则“${row.name}”的通知统计次数吗？`, '重置确认', { type: 'warning' });
    // PRG-08 重置通知次数按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
    rowAction.value = 'resetNtf:' + row.id;
    await resetRuleNotificationCount(row.id);
    ElMessage.success('通知统计次数已重置');
    loadRules();
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error('重置失败');
  } finally {
    rowAction.value = '';
  }
}

function handleDelete(row) {
  if (!ensurePermission('monitor:rule:delete')) return;
  ElMessageBox.confirm(`确定要删除规则"${row.name}"吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
      rowAction.value = 'del:' + row.id;
      try {
        await deleteRule(row.id);
        ElMessage.success('删除成功');
        loadRules();
      } catch (error) {
        console.warn('[RuleList] 规则删除失败', error);
        // 删除失败仅提示（拦截器已 toast 具体原因），删除失败后列表保持原状
        ElMessage.error('删除失败');
      } finally {
        rowAction.value = '';
      }
    })
    .catch(err => {
      if (err !== 'cancel' && err !== 'close') console.warn('[RuleList] 删除确认流程异常', err);
    });
}

async function handleToggleEnabled(row) {
  if (!ensurePermission('monitor:rule:toggle')) return;
  // PRG-08 开关行级转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
  toggleLoading.value = row.id;
  try {
    await toggleRule(row.id, row.enabled === 1 ? 0 : 1);
    ElMessage.success('状态已更新');
  } catch (error) {
    console.warn('[RuleList] 规则启停更新失败', error);
    // 更新失败回滚开关展示值并提示；异常已由拦截器统一记录，无需再抛
    row.enabled = row.enabled === 1 ? 0 : 1;
    ElMessage.error('更新失败');
  } finally {
    toggleLoading.value = '';
  }
}

function getMetricStatus(metric) {
  const valid =
    metric &&
    String(metric.metricName || '').trim() &&
    String(metric.field || '').trim() &&
    metric.field !== '*' &&
    String(metric.operator || '').trim() &&
    metric.threshold !== null &&
    metric.threshold !== undefined &&
    String(metric.threshold).trim() !== '';
  return valid ? { ok: true, label: '正常', type: 'success' } : { ok: false, label: '不正常', type: 'danger' };
}

function addMetric() {
  //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（系统类告警指标行带时间窗与聚合默认值）
  if (form.alertType === 'SYSTEM') {
    // 修复：默认指标名称带出预置项的中文名，而不是留空显示占位符"订单总量"
    const def = SYSTEM_METRICS.CONNECTION[0];
    form.metrics.push({
      metricName: def.label,
      field: def.key,
      operator: '>',
      threshold: 0,
      windowMinutes: 5,
      aggFunc: 'SUM'
    });
    return;
  }
  form.metrics.push({
    metricName: '',
    field: '*',
    operator: '>',
    threshold: 0
  });
}

function removeMetric(index) {
  form.metrics.splice(index, 1);
}

//@AI-GEN:2026-11-11 [FIX] by [GLM] ZR 补实现：执行频率下拉 @change 绑定的本函数此前未定义，
// 选择预设频率不会同步生成 cronExpression（始终提交旧值，调度与所选频率不符）
function handleFrequencyChange(value) {
  if (value === 'custom') return;
  const cronMap = {
    '5m': '0 */5 * * * ?',
    '15m': '0 */15 * * * ?',
    '30m': '0 */30 * * * ?',
    '1h': '0 0 * * * ?',
    daily9: '0 0 9 * * ?',
    weekly1: '0 0 9 ? * MON'
  };
  if (cronMap[value]) form.cronExpression = cronMap[value];
}

// 后端 DTO 使用 Integer(0/1)：Boolean/枚举值统一归一（原嵌套三元提取，Sonar S3358）
function normalizeEnabled(value) {
  if (value === true) return 1;
  if (value === false) return 0;
  return Number(value ?? 1);
}

function submitForm() {
  formRef.value.validate(async valid => {
    if (!valid) return;

    submitLoading.value = true;

    try {
      // 序列化为 JSON
      const submitData = {
        ...form,
        // 后端 DTO 使用 Integer(0/1)，而 el-switch 默认会产生 Boolean（嵌套三元提取为独立函数）
        enabled: normalizeEnabled(form.enabled),
        // 后端字段为 JSON 字符串，不能直接提交数组
        channelIds: JSON.stringify((form.channelIds || []).map(String)),
        metricFields: JSON.stringify(form.metrics || []),
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警方式序列化；未勾选站内方式时位置提交空）
        alertMethods: JSON.stringify(form.alertMethods || []),
        alertPosition: hasSiteMethod.value ? form.alertPosition || 'TOP_RIGHT' : null,
        alertType: form.alertType || 'DATASET',
        alertLevel: form.alertLevel || 'MEDIUM', //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
        //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB（执行用户：数据集系统参数注入所需身份）
        execUserId: form.execUserId || userStore.userInfo?.id || null
      };
      delete submitData._previousDatasetId;
      delete submitData._datasetChanging;

      if (form.id) {
        await updateRule(form.id, submitData);
        ElMessage.success('更新成功');
      } else {
        await createRule(submitData);
        ElMessage.success('创建成功');
      }

      dialogVisible.value = false;
      loadRules();
    } catch (error) {
      ElMessage.error(error.message || '操作失败');
    } finally {
      submitLoading.value = false;
    }
  });
}

function resetForm() {
  form.id = null;
  form.name = '';
  //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新字段重置）
  form.systemPreset = 0;
  form.description = '';
  form.alertType = 'DATASET';
  form.alertMethods = ['EMAIL'];
  form.alertPosition = 'TOP_RIGHT';
  form.alertLevel = 'MEDIUM';
  form.datasetId = null;
  form.channelIds = [];
  form.notificationLimit = 0;
  form.notificationCount = 0;
  form._previousDatasetId = null;
  form._datasetChanging = false;
  form.datasourceId = null;
  form.datasetTableName = '';
  form.execUserId = userStore.userInfo?.id || null;
  form.metrics = [];
  form.cronExpression = '0 */5 * * * ?';
  form.enabled = 1;

  formRef.value?.clearValidate();
}

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警方式/位置/类型的展示辅助）
function parseAlertMethods(value) {
  if (Array.isArray(value)) return value;
  if (value === null || value === undefined || value === '') return ['EMAIL'];
  try {
    const parsed = typeof value === 'string' ? JSON.parse(value) : value;
    if (Array.isArray(parsed) && parsed.length > 0) return parsed;
  } catch {
    /* ignore */
  }
  return ['EMAIL'];
}

function methodLabel(method) {
  const map = { SITE_POPUP: '站内弹窗通知', SITE_GLOBAL: '站内全局提示', EMAIL: '邮箱通知' };
  return map[method] || method;
}

function alertTypeLabel(type) {
  return type === 'SYSTEM' ? '系统预置告警' : '自定义数据集指标';
}

function positionLabel(position) {
  const map = { TOP: '顶部提示条', TOP_RIGHT: '右上角弹窗', BOTTOM_RIGHT: '右下角弹窗', CENTER: '居中弹窗' };
  return map[position] || position || '-';
}

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（告警等级展示辅助）
function levelLabel(level) {
  const map = { LOW: '一般', MEDIUM: '重要', HIGH: '紧急' };
  return map[level] || '重要';
}

function levelTag(level) {
  const map = { LOW: 'info', MEDIUM: 'warning', HIGH: 'danger' };
  return map[level] || 'warning';
}

function channelNameOf(id) {
  const channel = channelList.value.find(item => String(item.id) === String(id));
  return channel?.name || `渠道${id}`;
}

function handleViewDetail(row) {
  detailData.value = row;
  detailVisible.value = true;
}

function formatTime(time) {
  return formatDateTime(time, '-');
}

function parseChannelIds(value) {
  if (Array.isArray(value)) return value;
  if (value === null || value === undefined || value === '') return [];
  if (typeof value === 'string') {
    const text = value.trim();
    if (!text) return [];
    try {
      const parsed = JSON.parse(text);
      if (Array.isArray(parsed)) return parsed;
    } catch {
      return text
        .split(',')
        .map(item => item.trim())
        .filter(Boolean);
    }
  }
  return [value];
}

function formatChannelLabel(channel) {
  const priority = Number(channel.priority);
  // 优先级文案（原嵌套三元提取为独立语句，Sonar S3358）
  let priorityText = '';
  if (Number.isFinite(priority)) {
    const priorityLabel = priority === 0 ? '高' : '低';
    priorityText = `，优先级${priority}（${priorityLabel}）`;
  }
  //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（渠道类型中文化）
  const typeMap = { EMAIL: '邮件', SMS: '短信', DINGTALK: '钉钉', WECHAT: '企业微信', SYSTEM_MESSAGE: '系统消息' };
  return `${channel.name}（${typeMap[channel.type] || channel.type}${priorityText}）`;
}

function parseMetricFields(jsonStr) {
  try {
    const parsed = typeof jsonStr === 'string' ? JSON.parse(jsonStr) : jsonStr;
    // 检查是对象数组还是简单字符串数组
    if (parsed && !Array.isArray(parsed) && typeof parsed === 'object') {
      return [parsed];
    }
    if (Array.isArray(parsed)) {
      // 如果是对象数组 {metricName, operator, threshold}
      if (parsed.length > 0 && parsed[0].metricName) {
        return parsed.map(m => `${m.metricName} ${m.operator} ${m.threshold}`);
      }
      // 如果是简单字符串数组 ["order_count", "total_amount"]
      return parsed;
    }
    return [];
  } catch (e) {
    console.error('parseMetricFields error:', e);
    return [];
  }
}

function getDatasetName(row) {
  const dataset = datasetList.value.find(
    item =>
      String(item.id) === String(row.datasetId) ||
      String(item.datasourceId) === String(row.datasourceId) ||
      String(item.dorisTable || item.name) === String(row.datasetTableName)
  );
  return dataset?.name || row.datasetName || row.datasetTableName || '-';
}

async function handleDatasetChange(datasetId) {
  const dataset = datasetList.value.find(item => String(item.id) === String(datasetId));
  if (!dataset || form._datasetChanging) return;
  const previousDatasetId = form._previousDatasetId;
  if (previousDatasetId && String(previousDatasetId) !== String(datasetId) && form.metrics.length > 0) {
    try {
      await ElMessageBox.confirm('切换数据集后，当前指标配置内容将被重置，是否继续？', '切换数据集提示', {
        confirmButtonText: '继续切换',
        cancelButtonText: '取消',
        type: 'warning'
      });
    } catch {
      form._datasetChanging = true;
      form.datasetId = previousDatasetId;
      form._datasetChanging = false;
      return;
    }
  }
  form.datasourceId = dataset.datasourceId;
  form.datasetTableName = dataset.name;
  form.metrics = [];
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（指标字段下拉 fieldOptionsLoading）
  fieldOptionsLoading.value = true;
  try {
    const res = await getDatasetFields(datasetId);
    datasetFields.value = res.data || [];
  } catch {
    datasetFields.value = [];
    ElMessage.warning('数据集字段加载失败，请稍后重试');
  } finally {
    fieldOptionsLoading.value = false;
  }
  form._previousDatasetId = datasetId;
}

function handleViewRecords(row) {
  router.push({ path: '/monitor/log', query: { ruleId: String(row.id), ruleName: row.name } });
}

async function handleExecuteNow(row) {
  if (!ensurePermission('monitor:rule:execute')) return;
  ElMessageBox.confirm(`确定要立即执行规则"${row.name}"吗？`, '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'info'
  })
    .then(async () => {
      // PRG-08 立即执行按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
      rowAction.value = 'exec:' + row.id;
      try {
        await executeRule(row.id);
        ElMessage.success('规则已执行，通知历史已生成');
      } catch (error) {
        ElMessage.error(error.message || '执行失败');
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {});
}

function handleSizeChange(val) {
  pageSize.value = val;
  pageNum.value = 1;
  loadRules();
}

function handlePageChange(val) {
  pageNum.value = val;
  loadRules();
}

async function loadDatasets() {
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集下拉 datasetOptionsLoading）
  datasetOptionsLoading.value = true;
  try {
    const { records } = await fetchAllPages(getDatasetPage);
    datasetList.value = records;
  } catch (error) {
    console.warn('[RuleList] 数据集下拉加载失败', error);
    // 下拉选项加载失败仅提示，页面主体（规则列表）不受影响
    ElMessage.error('获取数据仓库数据集失败');
  } finally {
    datasetOptionsLoading.value = false;
  }
}

async function loadChannels() {
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（渠道下拉 channelOptionsLoading）
  channelOptionsLoading.value = true;
  try {
    const { records } = await fetchAllPages(getChannelPage);
    channelList.value = records.filter(item => {
      if (!(item.enabled === 1 || item.enabled === true)) return false;
      //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM_MESSAGE 系统消息渠道可被规则绑定，定向通知接收人）
      if (item.type === 'SYSTEM_MESSAGE') return true;
      if (item.type !== 'EMAIL') return false;
      try {
        const config = typeof item.config === 'string' ? JSON.parse(item.config) : item.config || {};
        return config.channelRole === 'RECEIVE' || Array.isArray(config.toEmails) || config.toEmail;
      } catch {
        return false;
      }
    });
  } catch (error) {
    console.warn('[RuleList] 通知渠道下拉加载失败', error);
    // 下拉选项加载失败仅提示，页面主体（规则列表）不受影响
    ElMessage.error('获取通知渠道失败');
  } finally {
    channelOptionsLoading.value = false;
  }
}

onMounted(() => {
  loadDatasets();
  loadChannels();
  loadRules();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.metric-tag {
  margin-right: 8px;
  margin-bottom: 4px;
}

/*AI-GEN:2026-10-14 [NEW] by [GLM] ZR（表头悬浮说明图标）*/
.header-with-tip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.header-tip-icon {
  color: var(--el-text-color-secondary);
  font-size: 14px;
  cursor: help;
}

.add-metric-btn {
  margin-top: 8px;
  width: 100%;
}

.form-tip {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.form-tip a {
  color: var(--el-color-primary);
  text-decoration: none;
}
</style>
