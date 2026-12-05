<template>
  <div class="page-container log-page tm-page">
    <div class="hero-bar">
      <div class="hero-leading">
        <el-button class="back-button" text @click="goBack">
          <el-icon><ArrowLeft /></el-icon>
          返回规则
        </el-button>
        <div class="hero-divider"></div>
        <div>
          <div class="eyebrow">MONITORING · EXECUTION LOG</div>
          <h2>
            执行记录<span v-if="route.query.ruleName" class="rule-name">{{ route.query.ruleName }}</span>
          </h2>
          <p>查看规则最近一次及历史执行结果</p>
        </div>
      </div>
      
      <div class="hero-stat">
        <strong>{{ total }}</strong><span>条记录</span>
      </div>
    </div>
    <el-card class="log-card tm-card" shadow="never">
      <div class="table-heading">
        <div><span class="status-dot"></span><span>运行明细</span></div>
        <el-tag v-if="route.query.ruleId" effect="plain" type="info">规则 ID：{{ route.query.ruleId }}</el-tag>
      </div>
      <div v-if="loading" class="ai-topbar-progress" />
      <el-table :data="records" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <el-table-column prop="ruleName" label="规则名称" min-width="180" />
        <el-table-column prop="runTime" label="执行时间" width="180" />
        <el-table-column prop="status" label="执行状态" width="120">
          <template #default="{ row }"
            ><el-tag :type="row.status === 'TRIGGERED' ? 'danger' : row.status === 'NORMAL' ? 'success' : 'warning'">{{
              row.status === 'TRIGGERED' ? '已触发告警' : row.status === 'NORMAL' ? '正常' : row.status
            }}</el-tag></template
          >
        </el-table-column>
        <el-table-column prop="durationMs" label="耗时(ms)" width="110" />
        <el-table-column label="告警判断" width="130">
          <template #default="{ row }"
            ><el-tag :type="row.status === 'TRIGGERED' ? 'danger' : 'success'" size="small">{{
              row.status === 'TRIGGERED' ? '已触发' : '未触发'
            }}</el-tag></template
          >
        </el-table-column>
        <el-table-column prop="errorMessage" label="告警说明" min-width="260" show-overflow-tooltip />
        <template #empty>
          <AiEmptyState
            v-if="!loading"
            compact
            description="暂无执行记录"
          />
        </template>
      </el-table>
      
      <div class="pagination-container tm-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="loadRecords"
          @current-change="loadRecords"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue';
import { ArrowLeft } from '@element-plus/icons-vue';
import { useRoute, useRouter } from 'vue-router';
import request from '@web/shared/src/utils/request';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';

const route = useRoute();
const router = useRouter();
const loading = ref(false);
const records = ref([]);
const pageNum = ref(1);
const pageSize = ref(50);
const total = ref(0);

function goBack() {
  router.push('/monitor/rule');
}

async function loadRecords() {
  if (!route.query.ruleId) return;
  loading.value = true;
  try {
    const res = await request({
      url: 'monitor/log/page',
      method: 'post',
      data: { ruleId: route.query.ruleId, pageNum: pageNum.value, pageSize: pageSize.value },
      processing: false
    });
    records.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } finally {
    loading.value = false;
  }
}

onMounted(loadRecords);
</script>

<style scoped>
/* 页面外壳、卡片、表格、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供；以下为该页自定义 hero 头 */
.hero-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 24px 28px;
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-card, 0);
  background: linear-gradient(120deg, var(--ai-bg-card) 0%, var(--ai-color-primary-bg) 100%);
  box-shadow: var(--ai-shadow-card);
}

.hero-leading {
  display: flex;
  align-items: center;
  gap: 18px;
}

.back-button {
  height: 36px;
  padding: 0 12px;
  color: var(--ai-color-primary);
  font-weight: 600;
  border-radius: 8px;
}

.back-button:hover {
  color: var(--ai-color-primary-strong);
  background: var(--ai-color-primary-bg-light);
}

.hero-divider {
  width: 1px;
  height: 46px;
  background: var(--ai-border-card);
}

.eyebrow {
  margin-bottom: 6px;
  color: var(--ai-text-muted);
  font-size: 11px;
  letter-spacing: 1.5px;
  font-weight: 700;
}

h2 {
  margin: 0;
  color: var(--ai-text-ink);
  font-size: 22px;
  line-height: 1.3;
}

.rule-name {
  margin-left: 10px;
  color: var(--ai-color-primary);
}

.hero-bar p {
  margin: 5px 0 0;
  color: var(--ai-text-faint);
  font-size: 13px;
}

.hero-stat {
  display: flex;
  align-items: baseline;
  gap: 7px;
  padding: 10px 16px;
  color: var(--ai-text-muted);
  border-radius: 10px;
  background: var(--ai-color-primary-bg-light);
}

.hero-stat strong {
  color: var(--ai-color-primary);
  font-size: 24px;
}

.hero-stat span {
  font-size: 12px;
}

.log-card {
  border-radius: var(--ai-radius-card, 0);
}

.table-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  color: var(--ai-text-body);
  font-size: 15px;
  font-weight: 700;
}

.table-heading > div {
  display: flex;
  align-items: center;
  gap: 8px;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--ai-color-success);
  box-shadow: 0 0 0 4px var(--ai-color-primary-bg-light);
}

</style>
