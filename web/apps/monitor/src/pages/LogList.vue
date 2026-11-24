<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控执行记录页：Figma 69:2 / hero 69:131；交互对齐 V1 LogList（ADV-118） -->
<template>
  <div class="monitor-page">
    <section class="monitor-hero">
      <div class="monitor-hero__leading">
        <el-button
          v-if="ruleId"
          class="monitor-hero__back"
          text
          @click="goBack"
        >
          <el-icon><ArrowLeft /></el-icon>
          <span>返回规则</span>
        </el-button>
        <span
          v-if="ruleId"
          class="monitor-hero__divider"
        />
        <div>
          <div class="monitor-hero__eyebrow">
            MONITORING · EXECUTION LOG
          </div>
          <h2 class="monitor-hero__title">
            执行记录<span
              v-if="ruleName"
              class="monitor-hero__rule"
            >{{ ruleName }}</span>
            <span
              v-else
              class="pill pill--neutral monitor-hero__scope"
            >全部规则执行记录</span>
          </h2>
          <p class="monitor-hero__desc">
            {{ ruleId ? '查看规则最近一次及历史执行结果' : '查看全部规则最近一次及历史执行结果' }}
          </p>
        </div>
      </div>
      <div class="monitor-hero__stat">
        <strong>{{ total }}</strong>
        <span>条记录</span>
      </div>
    </section>

    <section class="monitor-card monitor-table-card">
      <div class="monitor-section-heading">
        <div class="monitor-section-heading__title">
          <span class="monitor-section-heading__dot" />
          <span>运行明细</span>
        </div>
        <span
          v-if="ruleId"
          class="pill pill--neutral"
        >规则 ID：{{ ruleId }}</span>
        <span
          v-else
          class="pill pill--neutral"
        >全部规则</span>
      </div>

      <div class="monitor-table-wrap">
        <div
          v-if="loading && !list.length"
          class="monitor-skeleton"
          aria-label="执行记录加载中"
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
            prop="ruleName"
            label="规则名称"
            min-width="180"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-strong">{{ row.ruleName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="执行时间"
            width="180"
          >
            <template #default="{ row }">
              <span class="monitor-cell-muted">{{ formatTime(row.runTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="执行状态"
            width="120"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="[`pill--${logStatusTone(row.status)}`, row.status === 'TRIGGERED' ? 'pill--pulse' : '']"
              >{{ logStatusLabel(row.status) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="耗时(ms)"
            width="110"
            align="right"
          >
            <template #default="{ row }">
              <span class="monitor-cell-muted">{{ row.durationMs ?? '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="告警判断"
            width="130"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="row.status === 'TRIGGERED' ? 'pill--danger' : 'pill--success'"
              >{{ row.status === 'TRIGGERED' ? '已触发' : '未触发' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="errorMessage"
            label="告警说明"
            min-width="260"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              {{ row.errorMessage || '-' }}
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              class="monitor-empty"
              :title="emptyTitle"
              :description="emptyDescription"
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
                v-else-if="ruleId"
                link
                type="primary"
                @click="goBack"
              >
                查看其他规则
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
  </div>
</template>

<script setup>
import '../styles/monitor.css'
import { computed, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'
import { EmptyState } from '@web/shared/src'
import { getMonitorLogPage } from '../api/monitor'
import useMonitorTable from '../composables/useMonitorTable'
import { formatTime, normalizeLog } from '../utils/monitor'

const route = useRoute()
const router = useRouter()

const ruleId = computed(() => String(route.query.ruleId || ''))
const ruleName = computed(() => String(route.query.ruleName || ''))

async function loadLogs(params, config) {
  // MonitorLogPageQuery.ruleId 为 @NotNull：无规则上下文时不发必然 400 的请求
  if (!ruleId.value) return { data: { records: [], total: 0 } }
  const payload = { ...params }
  payload.ruleId = ruleId.value
  const res = await getMonitorLogPage(payload, config)
  const page = res?.data
  if (page && Array.isArray(page.records)) page.records = page.records.map(normalizeLog)
  return res
}

const { loading, list, total, query, error, load } = useMonitorTable(
  'monitor:log:query',
  loadLogs,
  { keyword: '' },
  { pageSize: 50, immediate: false }
)

const emptyTitle = computed(() => {
  if (error.value) return '执行记录加载失败'
  return ruleId.value ? '该规则暂无执行记录' : '暂无监控日志'
})

const emptyDescription = computed(() => {
  if (error.value) return error.value
  if (!ruleId.value) return '执行记录按规则查询：请从「监控规则」列表点击「执行记录」进入。'
  return '该规则尚未产生执行结果；可返回规则列表手动触发一次。'
})

function logStatusLabel(status) {
  if (status === 'TRIGGERED') return '已触发告警'
  if (status === 'NORMAL') return '正常'
  return status || '-'
}

function logStatusTone(status) {
  if (status === 'TRIGGERED') return 'danger'
  if (status === 'NORMAL') return 'success'
  return 'warning'
}

function goBack() {
  router.push('/monitor/rule')
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

watch(ruleId, () => {
  load(true)
})

onMounted(() => {
  load()
})
</script>

<style scoped>
.monitor-hero__title {
  overflow: hidden;
  text-overflow: ellipsis;
}

.monitor-hero__rule {
  display: inline-block;
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  vertical-align: bottom;
}

.monitor-hero__scope {
  margin-left: 10px;
  vertical-align: middle;
}

@media (width <= 560px) {
  .monitor-hero__rule {
    max-width: 180px;
  }

  .monitor-hero__scope {
    margin-left: 0;
    margin-top: 4px;
  }
}
</style>
