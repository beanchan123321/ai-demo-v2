<template>
  <div class="log-page tm-page">
    <!-- 搜索区：横向弹性换行，窄屏自动折行 -->
    <el-card shadow="never" class="search-card tm-card">
      <el-form @submit.prevent :inline="true" :model="queryForm" class="filter-bar filter-bar--form">
        <el-form-item label="用户名">
          <el-input v-model="queryForm.username" clearable placeholder="用户名" style="width: 160px" />
        </el-form-item>
        <el-form-item label="访问URI">
          <el-input v-model="queryForm.accessUri" clearable placeholder="访问路径" style="width: 220px" />
        </el-form-item>
        <el-form-item label="时间范围">
          
          <AiDateRangeInput
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            :prefix-icon="Calendar"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="queryForm.keyword" clearable placeholder="URI/用户名/权限/IP" style="width: 240px" />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 表格 -->
    <el-card shadow="never" class="table-card tm-card ai-card-tech">
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="tableData"
        :loading="loading"
        empty-text="暂无访问审计记录"
        :title-prop="row => row.username || row.userId || '-'"
        :status-prop="row => ({ label: row.httpMethod || 'GET', type: 'info' })"
        :fields="[
          { label: '访问URI', prop: 'accessUri' },
          { label: '原因/权限', prop: 'requiredPerm' },
          { label: 'IP', prop: 'ip' },
          { label: '时间', formatter: row => formatDateTime(row.createTime) }
        ]"
        :page-num="queryForm.pageNum"
        :page-size="queryForm.pageSize"
        :total="total"
        @update:page-num="val => { queryForm.pageNum = val; loadData(); }"
      />
      <el-table v-else :data="tableData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <template #empty><AiEmptyState compact description="暂无访问审计记录" /></template>
        <el-table-column prop="userId" label="用户ID" width="180" />
        <el-table-column prop="username" label="用户名" width="130">
          <template #default="{ row }">
            {{ row.username || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="accessUri" label="访问URI" min-width="250" show-overflow-tooltip />
        <el-table-column prop="httpMethod" label="方法" width="90" />
        <el-table-column prop="requiredPerm" label="原因/权限" min-width="180" show-overflow-tooltip />
        <el-table-column prop="ip" label="IP" width="140" />
        <el-table-column prop="userAgent" label="User-Agent" min-width="200" show-overflow-tooltip />
        <el-table-column
          prop="createTime"
          label="时间"
          width="170"
          :formatter="row => formatDateTime(row.createTime)"
        />
      </el-table>

      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="queryForm.pageNum"
          v-model:page-size="queryForm.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="loadData"
          @current-change="loadData"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Calendar } from '@element-plus/icons-vue';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import { AiDateRangeInput, AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
import { getAccessAuditLogPage } from '@web/shared/src/api/log';

const loading = ref(false);
const tableData = ref([]);
const total = ref(0);
const dateRange = ref(null);

const queryForm = reactive({
  pageNum: 1,
  pageSize: 10,
  username: '',
  accessUri: '',
  keyword: '',
  startTime: '',
  endTime: ''
});

async function loadData() {
  loading.value = true;
  try {
    const params = { ...queryForm };
    if (dateRange.value && dateRange.value.length === 2) {
      params.startTime = dateRange.value[0];
      params.endTime = dateRange.value[1];
    } else {
      params.startTime = '';
      params.endTime = '';
    }
    try {
      const res = await getAccessAuditLogPage(params);
      if (res.code === 200) {
        tableData.value = res.data.records || [];
        total.value = Number(res.data.total) || 0;
      }
    } catch (e) {
      // 【体验修复】接口失败只清空列表并由拦截器统一提示（Sonar S2486：异常随 console 一并落日志便于排查），
      // 不再让未捕获的 Promise 拒绝冒泡到全局错误边界、把整页替换成错误页
      console.error('[AccessAuditLog] 审计日志查询失败:', e);
      tableData.value = [];
      total.value = 0;
    }
  } finally {
    loading.value = false;
  }
}

let _filterTimer = null;
watch([() => JSON.stringify({ ...queryForm, pageNum: 0, pageSize: 0 }), dateRange], () => {
  if (_filterTimer) clearTimeout(_filterTimer);
  _filterTimer = setTimeout(() => { queryForm.pageNum = 1; loadData(); }, 300);
});

onMounted(() => loadData());
</script>

<style scoped>
/* 页面外壳、卡片、表格、筛选栏、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
</style>
