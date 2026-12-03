<template>
  <AiPageShell class="ai-settings-page">
    <!-- 顶部栏 -->
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="settings-toolbar">
        <div class="settings-toolbar__title">
          <span class="page-heading">安全护栏与租户配额</span>
          <el-tag
            size="small"
            effect="plain"
          >
            ai-gateway-service
          </el-tag>
        </div>
        <div class="ai-filter-actions">
          <el-button
            class="ai-btn-secondary ai-btn-refresh"
            :class="{ 'is-spinning': refreshSpinning }"
            :icon="Refresh"
            @click="onRefreshAll"
          >
            刷新状态
          </el-button>
        </div>
      </div>
    </el-card>

    <el-skeleton
      v-if="initialLoading"
      animated
      :rows="8"
      class="ai-shimmer"
    />

    <template v-else>
      <div class="settings-grid">
        <!-- 全局安全护栏配置 -->
        <el-card
          shadow="never"
          class="tm-card ai-card-tech panel-card"
        >
          <template #header>
            <div class="panel-header">
              <span>输入 / 输出安全护栏策略</span>
              <el-tag
                size="small"
                type="success"
              >
                内置越狱规则 {{ guardrail.builtinRuleCount }} 条
              </el-tag>
            </div>
          </template>

          <el-form
            label-width="140px"
            class="guardrail-form"
          >
            <el-form-item label="前置越狱/注入拦截">
              <el-switch
                v-model="guardrail.jailbreakEnabled"
                :disabled="!canEdit"
              />
            </el-form-item>
            <el-form-item label="后置敏感输出脱敏">
              <el-switch
                v-model="guardrail.outputSanitizeEnabled"
                :disabled="!canEdit"
              />
            </el-form-item>
            <el-form-item label="自定义违禁词">
              <div class="blocked-words-box">
                <div class="blocked-tags">
                  <el-tag
                    v-for="word in guardrail.blockedWords"
                    :key="word"
                    :closable="canEdit"
                    size="small"
                    class="pill-tag"
                    @close="removeBlockedWord(word)"
                  >
                    {{ word }}
                  </el-tag>
                  <span
                    v-if="!guardrail.blockedWords.length"
                    class="muted-hint"
                  >
                    暂无自定义违禁词
                  </span>
                </div>
                <div
                  v-if="canEdit"
                  class="add-word-row"
                >
                  <el-input
                    v-model="newWord"
                    placeholder="输入违禁词后回车或点击添加"
                    size="small"
                    style="width: 220px"
                    @keyup.enter="addBlockedWord"
                  />
                  <el-button
                    class="ai-btn-secondary"
                    size="small"
                    :icon="Plus"
                    @click="addBlockedWord"
                  >
                    添加
                  </el-button>
                </div>
              </div>
            </el-form-item>
            <el-form-item v-if="canEdit">
              <el-button
                class="ai-btn-primary ai-btn-lock"
                :icon="Check"
                :loading="guardrailSubmit.saving.value"
                @click="guardrailSubmit.run()"
              >
                {{ guardrailSubmit.submitLabel.value === '保存' ? '保存护栏策略' : guardrailSubmit.submitLabel.value }}
              </el-button>
            </el-form-item>
          </el-form>
        </el-card>

        <!-- 租户配额配置 -->
        <el-card
          shadow="never"
          class="tm-card ai-card-tech panel-card"
        >
          <template #header>
            <div class="panel-header">
              <span>租户 QPS 与每日 Token 配额</span>
              <el-tag
                size="small"
                :type="quota.isEnabled === 1 ? 'success' : 'info'"
              >
                {{ quota.isEnabled === 1 ? '限流已启用' : '限流未启用' }}
              </el-tag>
            </div>
          </template>

          <el-form
            label-width="140px"
            class="quota-form"
          >
            <el-form-item label="启用配额熔断">
              <el-switch
                v-model="quota.isEnabled"
                :active-value="1"
                :inactive-value="0"
                :disabled="!canEdit"
              />
            </el-form-item>
            <el-form-item label="每秒请求上限 (QPS)">
              <el-input-number
                v-model="quota.qpsLimit"
                :min="1"
                :max="10000"
                :disabled="!canEdit"
              />
            </el-form-item>
            <el-form-item label="每日 Token 上限">
              <el-input-number
                v-model="quota.dailyTokenLimit"
                :min="1000"
                :max="1000000000"
                :step="10000"
                :disabled="!canEdit"
                style="width: 220px"
              />
            </el-form-item>
            <el-form-item v-if="canEdit">
              <el-button
                class="ai-btn-primary ai-btn-lock"
                :icon="Check"
                :loading="quotaSubmit.saving.value"
                @click="quotaSubmit.run()"
              >
                {{ quotaSubmit.submitLabel.value === '保存' ? '保存配额设置' : quotaSubmit.submitLabel.value }}
              </el-button>
            </el-form-item>
          </el-form>
        </el-card>
      </div>

      <!-- 系统内置注入拦截与输出脱敏规则清单 -->
      <div class="settings-grid">
        <el-card
          shadow="never"
          class="tm-card ai-card-tech panel-card"
        >
          <template #header>
            <div class="panel-header">
              <span>系统内置注入检测规则 ({{ guardrail.builtinInputRules.length }})</span>
              <el-tag
                size="small"
                :type="guardrail.jailbreakEnabled ? 'success' : 'info'"
              >
                {{ guardrail.jailbreakEnabled ? '已启用拦截' : '已关闭' }}
              </el-tag>
            </div>
          </template>
          <el-table
            :data="guardrail.builtinInputRules"
            size="small"
            stripe
          >
            <el-table-column
              prop="code"
              label="编号"
              width="75"
            />
            <el-table-column
              prop="name"
              label="规则名称"
              width="140"
            />
            <el-table-column
              prop="action"
              label="动作"
              width="80"
              align="center"
            >
              <template #default="{ row }">
                <el-tag
                  size="small"
                  type="danger"
                >
                  {{ row.action }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="description"
              label="检测说明"
              min-width="180"
              show-overflow-tooltip
            />
          </el-table>
        </el-card>

        <el-card
          shadow="never"
          class="tm-card ai-card-tech panel-card"
        >
          <template #header>
            <div class="panel-header">
              <span>系统内置输出脱敏规则 ({{ guardrail.builtinOutputRules.length }})</span>
              <el-tag
                size="small"
                :type="guardrail.outputSanitizeEnabled ? 'success' : 'info'"
              >
                {{ guardrail.outputSanitizeEnabled ? '已启用脱敏' : '已关闭' }}
              </el-tag>
            </div>
          </template>
          <el-table
            :data="guardrail.builtinOutputRules"
            size="small"
            stripe
          >
            <el-table-column
              prop="code"
              label="编号"
              width="75"
            />
            <el-table-column
              prop="name"
              label="规则名称"
              width="145"
            />
            <el-table-column
              prop="action"
              label="动作"
              width="105"
              align="center"
            >
              <template #default="{ row }">
                <el-tag
                  size="small"
                  type="warning"
                >
                  {{ row.action }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="description"
              label="脱敏说明"
              min-width="180"
              show-overflow-tooltip
            />
          </el-table>
        </el-card>
      </div>

      <!-- 近 7 天调用与 Token 概览 -->
      <div class="kpi-grid">
        <el-card
          v-for="kpi in kpiList"
          :key="kpi.label"
          shadow="never"
          class="kpi-card ai-card-tech"
        >
          <div class="kpi-label">
            {{ kpi.label }}
          </div>
          <div class="kpi-value ai-kpi-num">
            {{ kpi.value }}
          </div>
        </el-card>
      </div>

      <el-card
        shadow="never"
        class="tm-card ai-card-tech"
      >
        <template #header>
          <div class="panel-header">
            <span>近 7 天网关调用与 Token 消耗趋势</span>
          </div>
        </template>
        <div
          ref="usageChartRef"
          class="usage-chart"
        />
      </el-card>
    </template>
  </AiPageShell>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { Check, Plus, Refresh } from '@element-plus/icons-vue';
import { AiPageShell } from '@web/shared';
import { hasPermission } from '@web/shared/src/utils/permission';
import echarts from '@web/shared/src/utils/echarts';
import { useFormSubmitFlow, useRefreshSpin } from '@web/shared/utils/formUX';
import { notifyError, notifySuccess } from '@web/shared/utils/notify';
import {
  getGuardrailSettings,
  getQuotaOverview,
  updateGuardrailSettings,
  updateQuotaSettings
} from '@web/shared/src/api/aiGateway/index.js';

const canEdit = computed(() => hasPermission('ai:guardrail:edit') || hasPermission('kb:ai-model:edit'));
const initialLoading = ref(true);
const newWord = ref('');
const usageChartRef = ref(null);
let chartInst = null;
let themeObserver = null;

const guardrail = reactive({
  jailbreakEnabled: true,
  outputSanitizeEnabled: true,
  builtinRuleCount: 6,
  blockedWords: [],
  builtinInputRules: [],
  builtinOutputRules: []
});

const quota = reactive({
  qpsLimit: 20,
  dailyTokenLimit: 1000000,
  isEnabled: 1,
  summary: {},
  dailyUsage: []
});

const kpiList = computed(() => {
  const s = quota.summary || {};
  const total = Number(s.totalCalls || 0);
  const success = Number(s.successCalls || 0);
  const rate = total > 0 ? `${Math.round((success * 1000) / total) / 10}%` : '100%';
  return [
    { label: '近 7 天总调用', value: total },
    { label: '调用成功率', value: rate },
    { label: 'Input Tokens', value: Number(s.totalInputTokens || 0) },
    { label: 'Output Tokens', value: Number(s.totalOutputTokens || 0) },
    { label: '平均延迟 (ms)', value: Number(s.avgLatencyMs || 0) }
  ];
});

const renderUsageChart = () => {
  if (!usageChartRef.value) return;
  if (!chartInst) {
    chartInst = echarts.init(usageChartRef.value);
  }
  const styles = getComputedStyle(document.documentElement);
  const brand = styles.getPropertyValue('--ai-brand').trim() || '#2563eb';
  const accent = styles.getPropertyValue('--ai-success').trim() || '#10b981';
  const textSub = styles.getPropertyValue('--ai-text-secondary').trim() || '#64748b';
  const border = styles.getPropertyValue('--ai-border-subtle').trim() || '#e2e8f0';

  const list = quota.dailyUsage || [];
  chartInst.setOption({
    color: [brand, accent],
    tooltip: { trigger: 'axis' },
    legend: { top: 0, textStyle: { color: textSub } },
    grid: { left: 48, right: 48, top: 36, bottom: 28 },
    xAxis: {
      type: 'category',
      data: list.map((i) => i.day),
      axisLabel: { color: textSub },
      axisLine: { lineStyle: { color: border } }
    },
    yAxis: [
      { type: 'value', name: '调用数', minInterval: 1, axisLabel: { color: textSub }, splitLine: { lineStyle: { color: border, type: 'dashed' } } },
      { type: 'value', name: 'Tokens', minInterval: 1, axisLabel: { color: textSub }, splitLine: { show: false } }
    ],
    series: [
      { name: '调用次数', type: 'bar', barMaxWidth: 20, data: list.map((i) => Number(i.calls || 0)) },
      { name: 'Token 消耗', type: 'line', yAxisIndex: 1, smooth: true, data: list.map((i) => Number(i.tokens || 0)) }
    ]
  }, true);
};

const loadAll = async () => {
  try {
    const [gRes, qRes] = await Promise.all([getGuardrailSettings(), getQuotaOverview({ days: 7 })]);
    const g = gRes?.data || {};
    guardrail.jailbreakEnabled = g.jailbreakEnabled !== false;
    guardrail.outputSanitizeEnabled = g.outputSanitizeEnabled !== false;
    guardrail.builtinRuleCount = Number(g.builtinRuleCount || 6);
    guardrail.blockedWords = Array.isArray(g.blockedWords) ? [...g.blockedWords] : [];
    guardrail.builtinInputRules = Array.isArray(g.builtinInputRules) ? g.builtinInputRules : [];
    guardrail.builtinOutputRules = Array.isArray(g.builtinOutputRules) ? g.builtinOutputRules : [];

    const q = qRes?.data || {};
    quota.qpsLimit = Number(q.qpsLimit || 20);
    quota.dailyTokenLimit = Number(q.dailyTokenLimit || 1000000);
    quota.isEnabled = q.isEnabled === 0 ? 0 : 1;
    quota.summary = q.summary || {};
    quota.dailyUsage = Array.isArray(q.dailyUsage) ? q.dailyUsage : [];
    initialLoading.value = false;
    await nextTick();
    renderUsageChart();
  } catch (err) {
    initialLoading.value = false;
    notifyError(err?.message || '加载安全护栏与配额失败');
  }
};

const { spinning: refreshSpinning, trigger: onRefreshAll } = useRefreshSpin(loadAll);

const addBlockedWord = () => {
  const w = newWord.value.trim();
  if (!w) return;
  if (!guardrail.blockedWords.includes(w)) {
    guardrail.blockedWords.push(w);
  }
  newWord.value = '';
};

const removeBlockedWord = (word) => {
  guardrail.blockedWords = guardrail.blockedWords.filter((w) => w !== word);
};

const guardrailSubmit = useFormSubmitFlow({
  submit: () => updateGuardrailSettings({
    jailbreakEnabled: guardrail.jailbreakEnabled,
    outputSanitizeEnabled: guardrail.outputSanitizeEnabled,
    blockedWords: guardrail.blockedWords
  }),
  onSuccess: () => notifySuccess('安全护栏策略已更新'),
  onError: (err) => notifyError(err?.message || '保存失败')
});

const quotaSubmit = useFormSubmitFlow({
  submit: () => updateQuotaSettings({
    qpsLimit: quota.qpsLimit,
    dailyTokenLimit: quota.dailyTokenLimit,
    isEnabled: quota.isEnabled
  }),
  onSuccess: () => notifySuccess('租户配额设置已更新'),
  onError: (err) => notifyError(err?.message || '保存失败')
});

const handleResize = () => chartInst?.resize();

onMounted(() => {
  loadAll();
  window.addEventListener('resize', handleResize);
  themeObserver = new MutationObserver(() => {
    if (!initialLoading.value) renderUsageChart();
  });
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-theme'] });
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize);
  themeObserver?.disconnect();
  chartInst?.dispose();
});
</script>

<style scoped>
.ai-settings-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.settings-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.settings-toolbar__title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-heading {
  font-size: 16px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.settings-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.panel-card {
  border-radius: var(--ai-radius-card, 0);
}

@media (width <= 1100px) {
  .settings-grid {
    grid-template-columns: 1fr;
  }
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
}

.blocked-words-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--ai-bg-subtle);
}

.blocked-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pill-tag {
  border-radius: 999px;
}

.muted-hint {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.add-word-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
}

.kpi-label {
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.kpi-value {
  margin-top: 8px;
  font-size: 24px;
  font-weight: 700;
  color: var(--ai-brand);
}

.usage-chart {
  width: 100%;
  height: 280px;
}

@media (width <= 1100px) {
  .settings-grid {
    grid-template-columns: 1fr;
  }

  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
