<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 通知历史页：Figma 67:2；字段/交互对齐 V1 HistoryList（ADV-118） -->
<template>
  <div class="monitor-page">
    <section class="monitor-filter-card">
      <el-form
        :model="query"
        class="monitor-filter-form"
        @submit.prevent
      >
        <el-form-item label="规则名称">
          <el-input
            v-model="query.ruleName"
            placeholder="请输入规则名称"
            clearable
            style="width: 200px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="通知渠道">
          <el-select
            v-model="query.channelType"
            placeholder="全部"
            clearable
            style="width: 130px"
          >
            <el-option
              label="钉钉机器人"
              value="DINGTALK"
            />
            <el-option
              label="企业微信"
              value="WECHAT"
            />
            <el-option
              label="阿里云 SMS"
              value="SMS"
            />
            <el-option
              label="邮箱推送"
              value="EMAIL"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="发送状态">
          <el-select
            v-model="query.sendStatus"
            placeholder="全部"
            clearable
            style="width: 110px"
          >
            <el-option
              label="已发送"
              value="SENT"
            />
            <el-option
              label="待发送"
              value="PENDING"
            />
            <el-option
              label="失败"
              value="FAILED"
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
      <div class="monitor-table-wrap">
        <div
          v-if="loading && !list.length"
          class="monitor-skeleton"
          aria-label="通知历史加载中"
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
            prop="id"
            label="ID"
            width="190"
            show-overflow-tooltip
          />
          <el-table-column
            prop="ruleName"
            label="规则名称"
            min-width="150"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-strong">{{ row.ruleName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="触发值"
            width="120"
            align="center"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="row.sendStatus === 'FAILED' ? 'pill--danger' : 'pill--warning'"
              >{{ row.triggerValue ?? '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="阈值"
            width="120"
            align="center"
          >
            <template #default="{ row }">
              <span class="pill pill--neutral">{{ row.expectedValue ?? '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="通知渠道"
            width="120"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="`pill--${channelTypeTone(row.channelType)}`"
              >{{ channelTypeLabel(row.channelType) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="通知内容"
            min-width="280"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <span class="monitor-cell-ellipsis">{{ row.notificationContent || '暂无通知内容' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="发送状态"
            width="150"
          >
            <template #default="{ row }">
              <span
                class="pill"
                :class="[`pill--${sendStatusTone(row.sendStatus)}`, row.sendStatus === 'FAILED' ? 'pill--pulse' : '']"
              >{{ sendStatusLabel(row.sendStatus) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="触发时间"
            width="180"
          >
            <template #default="{ row }">
              <span class="monitor-cell-muted">{{ formatTime(row.triggerTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="200"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  @click="openDetail(row)"
                >
                  详情
                </el-button>
              </div>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              class="monitor-empty"
              :title="error ? '通知历史加载失败' : '暂无通知历史'"
              :description="error ? error : '规则触发后，发送记录会在这里留痕。'"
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
      v-model="detailVisible"
      class="monitor-dialog"
      title="通知详情"
      width="800px"
      top="6vh"
    >
      <div
        v-if="detailData"
        v-loading="detailLoading"
        class="history-detail"
      >
        <div class="monitor-detail-meta">
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">规则 ID</span>
            <span class="monitor-detail-meta__value">{{ detailData.ruleId || '-' }}</span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">规则名称</span>
            <span class="monitor-detail-meta__value">{{ detailData.ruleName || '-' }}</span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">触发值</span>
            <span class="monitor-detail-meta__value">
              <span
                class="pill"
                :class="detailData.sendStatus === 'FAILED' ? 'pill--danger' : 'pill--warning'"
              >{{ detailData.triggerValue ?? '-' }}</span>
            </span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">阈值</span>
            <span class="monitor-detail-meta__value">
              <span class="pill pill--neutral">{{ detailData.expectedValue ?? '-' }}</span>
            </span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">通知渠道</span>
            <span class="monitor-detail-meta__value">
              <span
                class="pill"
                :class="`pill--${channelTypeTone(detailData.channelType)}`"
              >{{ channelTypeLabel(detailData.channelType) }}</span>
            </span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">发送状态</span>
            <span class="monitor-detail-meta__value">
              <span
                class="pill"
                :class="`pill--${sendStatusTone(detailData.sendStatus)}`"
              >{{ sendStatusLabel(detailData.sendStatus) }}</span>
            </span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">触发时间</span>
            <span class="monitor-detail-meta__value">{{ formatTime(detailData.triggerTime) }}</span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">发送时间</span>
            <span class="monitor-detail-meta__value">{{ formatTime(detailData.sentTime) }}</span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">接收者</span>
            <span class="monitor-detail-meta__value">{{ detailData.recipient || '-' }}</span>
          </div>
          <div class="monitor-detail-meta__item">
            <span class="monitor-detail-meta__label">渠道名称</span>
            <span class="monitor-detail-meta__value">{{ detailData.channelName || '-' }}</span>
          </div>
        </div>

        <div class="monitor-notification-card">
          <div class="monitor-notification-card__title">
            <span>通知内容</span>
            <span
              class="pill"
              :class="`pill--${sendStatusTone(detailData.sendStatus)}`"
            >{{ sendStatusLabel(detailData.sendStatus) }}</span>
          </div>
          <div class="monitor-notification-card__body">
            {{ detailData.notificationContent || '暂无通知内容' }}
          </div>
        </div>

        <el-alert
          v-if="detailData.sendStatus === 'FAILED' && detailData.errorMessage"
          :title="`发送失败：${detailData.errorMessage}`"
          type="error"
          :closable="false"
          show-icon
        />
      </div>
      <template #footer>
        <div class="monitor-dialog-footer">
          <el-button @click="detailVisible = false">
            关闭
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import '../styles/monitor.css'
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { RefreshLeft, Search } from '@element-plus/icons-vue'
import { EmptyState } from '@web/shared/src'
import { getHistoryDetail, getHistoryPage } from '../api/monitor'
import useMonitorTable from '../composables/useMonitorTable'
import {
  channelTypeLabel,
  channelTypeTone,
  formatTime,
  normalizeHistory,
  sendStatusLabel,
  sendStatusTone
} from '../utils/monitor'

const route = useRoute()
const initialRuleName = String(route.query.ruleName || '')

async function loadHistory(params, config) {
  const res = await getHistoryPage(params, config)
  const page = res?.data
  if (page && Array.isArray(page.records)) page.records = page.records.map(normalizeHistory)
  return res
}

const { loading, list, total, query, error, load } = useMonitorTable(
  'monitor:history:query',
  loadHistory,
  { ruleName: initialRuleName, channelType: null, sendStatus: null },
  { pageSize: 10 }
)

function handleSearch() {
  load(true)
}

function handleReset() {
  query.ruleName = ''
  query.channelType = null
  query.sendStatus = null
  load(true)
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

const detailVisible = ref(false)
const detailData = ref(null)
const detailLoading = ref(false)
let detailSeq = 0

async function openDetail(row) {
  // 先用行数据占位，再按 POST /history/detail {id} 拉取详情（recipient 等服务端已脱敏）
  const seq = ++detailSeq
  detailData.value = normalizeHistory(row)
  detailVisible.value = true
  detailLoading.value = true
  try {
    const res = await getHistoryDetail(row.id)
    if (seq !== detailSeq) return
    if (res?.data) detailData.value = normalizeHistory({ ...row, ...res.data })
  } catch {
    /* 请求层已提示，保留行数据展示 */
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}
</script>

<style scoped>
.history-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
