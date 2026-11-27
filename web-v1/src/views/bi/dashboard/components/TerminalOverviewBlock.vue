<!--AI-GEN:2026-10-21 [NEW] by [GLM] CHB-->
<template>
  <div class="terminal-overview" :class="{ compact: rows.length > 0 }" :style="{ '--comp-adj': fontAdj }">
    <header class="overview-header">
      <strong>{{ props.comp.props.title || '终端概览' }}</strong>
      <span class="overview-total"
        >告警/总数：{{ statAlarm ?? alarmedDeviceCount }}/{{ totalDisplay
        }}{{ !noMore && rows.length && totalCount == null ? '+' : '' }}</span
      >
    </header>
    <div class="overview-content">
      <aside class="terminal-list">
        <label class="terminal-search">
          <span>⌕</span>
          <input v-model="keyword" placeholder="请输入终端名称" />
        </label>
        <div class="terminal-items" ref="listEl" @scroll="onListScroll" @wheel.passive="onWheelDown">
          <button
            v-for="row in renderRows"
            :key="rowKey(row, indexOfRow(row))"
            type="button"
            :class="['terminal-item', { active: selectedIndex === indexOfRow(row) }]"
            @click="selectedIndex = indexOfRow(row)"
          >
            <span class="terminal-name">{{ displayName(row) }}</span>
            <i v-if="hasAlarm(row)" class="alarm-dot" />
          </button>
          <div v-if="!renderRows.length" class="terminal-empty">
            {{ loading ? '正在加载终端信息…' : '暂无终端数据' }}
          </div>
          <div v-else-if="!keyword && !noMore" class="terminal-more">
            已加载 {{ rows.length }}/{{ totalDisplay }}，滚动加载更多
          </div>
        </div>
      </aside>
      <section class="terminal-detail">
        <template v-if="selectedTerminal">
          <div class="detail-heading">
            <strong>{{ displayName(selectedTerminal) }}</strong>
          </div>
          <div class="metric-row">
            <div class="metric-card">
              <span class="metric-icon fault">!</span>
              <span class="metric-label">未处理故障</span>
              <strong
                >{{
                  valueOf(selectedTerminal, [
                    'inspection_fault_unresolved_total',
                    'unhandled_fault_count',
                    'fault_count',
                    '未处理故障',
                    '故障数'
                  ]) || 0
                }}个</strong
              >
            </div>
            <div class="metric-card">
              <span class="metric-icon inspection">◷</span>
              <span class="metric-label">未巡检时长</span>
              <strong>{{ inspectionDuration(selectedTerminal) }}</strong>
            </div>
          </div>
          <div class="detail-rows">
            <div v-for="item in detailItems" :key="item.label" class="detail-row">
              <span class="detail-label"
                ><i>{{ item.icon }}</i
                >{{ item.label }}</span
              >
              <span class="detail-value" :title="item.value">{{ item.value || '—' }}</span>
            </div>
          </div>
        </template>
        <div v-else class="detail-placeholder">{{ loading ? '正在加载终端信息…' : '请选择终端' }}</div>
      </section>
    </div>
  </div>
</template>
<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import { useResolutionFontScale } from './useResolutionFontScale';
import { getCachedDatasetFields } from '@/utils/datasetMetaCache';
import { getChartData } from '@/api/bi';

// 2560 等大屏下正文缩小 2px 的分辨率系数（1440 等小屏保持设计值）
const { fontAdj } = useResolutionFontScale();

const props = defineProps({
  comp: { type: Object, required: true },
  panelId: { type: [String, Number], default: null },
  //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（接收画布过滤组件条件，随「应用/重置」重载数据）
  panelFilters: { type: Array, default: () => [] }
});
const rows = ref([]);
const fields = ref([]);
const loading = ref(false);
const keyword = ref('');
const selectedIndex = ref(0);
//@AI-GEN:2026-11-08 [MOD] by [GLM] CHB - 首屏分页 100 条+触底增量+字段白名单投影（原 getChartDataPaged 全量拉取 1085+ 行，SM4 加密响应体过大）
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 首屏50条（SM4加密响应体随页增大线性膨胀，50条兼顾信息量与解密耗时）
const PAGE_SIZE = 50;
const pageOffset = ref(0);
const totalCount = ref(null);
const pageShort = ref(false);
const listEl = ref(null);
const noMore = computed(() => pageShort.value || (totalCount.value != null && rows.value.length >= totalCount.value));
const totalDisplay = computed(() => totalCount.value ?? rows.value.length);
const renderRows = computed(() => filteredRows.value.slice(0, 1000)); //@AI-GEN:2026-11-08 [NEW] by [GLM] CHB DOM 渲染上限（与会议组件同款）

const findField = (row, candidates) => {
  const keys = Object.keys(row || {});
  const direct = candidates.find(name => keys.includes(name));
  if (direct) return row[direct];
  const key = keys.find(k => candidates.some(name => k.toLowerCase() === name.toLowerCase()));
  return key ? row[key] : '';
};
const valueOf = (row, candidates) => findField(row, candidates);
const displayName = row =>
  String(
    valueOf(row, ['display_name', 'terminal_name', 'terminalName', 'name', '终端名称', '显示名称']) || '未命名终端'
  );
const rowKey = (row, index) =>
  String(valueOf(row, ['id', 'terminal_id', 'terminalId', 'terminal_uri', 'terminalUri']) || index);
const indexOfRow = row => rows.value.indexOf(row);
const hasAlarm = row => faultCountFor(row) > 0;
// 未处理故障数：数据集字段为 inspection_fault_unresolved_total
const faultCountFor = row =>
  Number(
    valueOf(row, ['inspection_fault_unresolved_total', 'unhandled_fault_count', 'fault_count', '告警数', '告警']) || 0
  );
// 顶部 告警/总数：有未处理故障的设备数量 / 设备总数量
const alarmedDeviceCount = computed(() => rows.value.filter(hasAlarm).length);
const filteredRows = computed(() => {
  const query = keyword.value.trim().toLowerCase();
  return query ? rows.value.filter(row => displayName(row).toLowerCase().includes(query)) : rows.value;
});
const selectedTerminal = computed(() => rows.value[selectedIndex.value] || filteredRows.value[0] || null);
const inspectionDuration = row => {
  // 手动/自动巡检取更近的一次（days_ago 更小者）
  const days = ['last_manual_inspection_days_ago', 'last_auto_inspection_days_ago']
    .map(name => Number(valueOf(row, [name])))
    .filter(v => Number.isFinite(v));
  if (days.length) return `${Math.max(0, Math.min(...days))}天`;
  const times = [
    'last_manual_inspection_time',
    'last_auto_inspection_time',
    'lastInspectionTime',
    'last_inspection_at',
    '最近巡检时间'
  ]
    .map(name => valueOf(row, [name]))
    .filter(Boolean)
    .map(v => new Date(String(v).replace(' ', 'T')).getTime())
    .filter(t => !Number.isNaN(t));
  if (times.length) return `${Math.max(0, Math.floor((Date.now() - Math.max(...times)) / 86400000))}天`;
  const direct = valueOf(row, ['inspection_duration', 'inspectionDuration', 'uninspected_duration', '未巡检时长']);
  if (direct !== '' && direct != null) return String(direct).match(/\d/) ? String(direct) : `${direct}天`;
  return '—';
};
const detailItems = computed(() => {
  const row = selectedTerminal.value || {};
  return [
    { icon: '◎', label: '呼叫地址', value: valueOf(row, ['call_address', 'callAddress', '呼叫地址']) },
    {
      icon: '↗',
      label: '终端URL',
      value: valueOf(row, ['terminal_uri', 'terminalUri', 'terminal_url', 'terminalUrl', '终端URL'])
    },
    { icon: '⌂', label: '所属单位', value: valueOf(row, ['org_name', 'orgName', 'organization_name', '所属单位']) },
    {
      icon: '▣',
      label: '品牌型号',
      value: [
        valueOf(row, ['device_brand', 'deviceBrand', 'brand', '品牌']),
        valueOf(row, ['device_mode', 'deviceMode', 'model', '型号'])
      ]
        .filter(Boolean)
        .join('-')
    },
    { icon: '⌁', label: '网络类型', value: networkLabel(valueOf(row, ['network_type', 'networkType', '网络类型'])) }
  ];
});
const networkLabel = value => ({ 1: '数据网', 2: '专线', 3: '资源池' })[value] || value || '';

let loadSeq = 0; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
// 字段白名单：组件展示仅依赖以下列，xAxis 按需投影（SM4 加密体积随字段数线性膨胀）
//@AI-GEN:2026-11-08 [NEW] by [GLM] CHB
const FIELD_WHITELIST = new Set([
  'display_name',
  'terminal_name',
  'name',
  '终端名称',
  '显示名称',
  'id',
  'terminal_id',
  'terminalId',
  'terminal_uri',
  'terminalUri',
  'terminal_url',
  'org_name',
  'orgName',
  'organization_name',
  'device_brand',
  'deviceBrand',
  'brand',
  'device_mode',
  'deviceMode',
  'model',
  'network_type',
  'networkType',
  'call_address',
  'callAddress',
  'inspection_fault_unresolved_total',
  'unhandled_fault_count',
  'fault_count',
  '告警数',
  '告警',
  'last_manual_inspection_days_ago',
  'last_auto_inspection_days_ago',
  'last_manual_inspection_time',
  'last_auto_inspection_time',
  'lastInspectionTime',
  'last_inspection_at',
  'inspection_duration',
  'inspectionDuration',
  'uninspected_duration'
]);
const buildDimensions = () => {
  const dims = fields.value
    .filter(
      field => field.extField !== 1 && field.extField !== true && (field.groupType === 'd' || field.groupType == null)
    )
    .map(field => ({
      originName: field.originName || field.name,
      name: field.name,
      deType: field.deType,
      groupType: 'd'
    }));
  // 未处理故障数、巡检天数是指标字段（groupType=q），需一并查询才有值
  // 静态常量集合改 Set.has（Sonar S7776）
  const quotaNames = new Set([
    'inspection_fault_unresolved_total',
    'last_manual_inspection_days_ago',
    'last_auto_inspection_days_ago'
  ]);
  const seen = new Set(dims.map(d => d.originName));
  fields.value
    .filter(field => quotaNames.has(field.originName || field.name) && !seen.has(field.originName || field.name))
    .forEach(field =>
      dims.push({ originName: field.originName || field.name, name: field.name, deType: field.deType, groupType: 'q' })
    );
  // 白名单投影：交集为空（自定义数据集字段名不匹配）时回退全字段，保持旧兼容
  const projected = dims.filter(d => FIELD_WHITELIST.has(d.originName) || FIELD_WHITELIST.has(d.name));
  return projected.length ? projected : dims;
};
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 告警项置顶（稳定排序）
const sortAlarmFirst = list => [...list].sort((a, b) => (hasAlarm(b) ? 1 : 0) - (hasAlarm(a) ? 1 : 0));
const fetchPage = async (datasetId, offset) => {
  const dims = buildDimensions();
  if (!dims.length) return { rows: [] };
  const panelFilters = Array.isArray(props.panelFilters) ? props.panelFilters : [];
  const dataRes = await getChartData(
    {
      panelId: props.panelId,
      tableId: datasetId,
      type: 'table-normal',
      xAxis: JSON.stringify(dims),
      yAxis: '[]',
      customFilter: panelFilters.length ? JSON.stringify(panelFilters) : undefined,
      resultCount: PAGE_SIZE,
      offset
    },
    { timeout: 120000 }
  );
  const data = dataRes.data || {};
  return { rows: Array.isArray(data.rows) ? data.rows : [], total: data.total };
};
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 分子全量口径：同数据集过滤"未处理故障>0"走服务端 COUNT（后端 table-normal 真实总数），失败回退按已加载行统计
const statAlarm = ref(null);
// 静态常量集合改 Set.has（Sonar S7776）
const ALARM_FIELDS = new Set(['inspection_fault_unresolved_total', 'unhandled_fault_count', 'fault_count']);
const resolveAlarmTotal = async (datasetId, seq) => {
  try {
    const fieldName = fields.value.map(f => f.originName || f.name).find(n => ALARM_FIELDS.has(n));
    if (!fieldName) return;
    const panelFilters = Array.isArray(props.panelFilters) ? props.panelFilters : [];
    const filters = [{ originName: fieldName, operator: '>', value: 0 }, ...panelFilters];
    const res = await getChartData(
      {
        panelId: props.panelId,
        tableId: datasetId,
        type: 'table-normal',
        xAxis: JSON.stringify([{ originName: fieldName, name: fieldName, deType: 2, groupType: 'q' }]),
        yAxis: '[]',
        customFilter: JSON.stringify(filters),
        resultCount: 1,
        offset: 0
      },
      { timeout: 60000 }
    );
    if (seq === loadSeq && res.data?.total != null) statAlarm.value = Number(res.data.total);
  } catch (e) {
    console.error('[TerminalOverviewBlock] alarm total failed', e);
  }
};
const loadRows = async () => {
  const seq = ++loadSeq;
  const datasetId = props.comp?.props?.datasetId;
  if (!datasetId) {
    rows.value = [];
    fields.value = [];
    totalCount.value = null;
    pageShort.value = false;
    return;
  }
  loading.value = true;
  try {
    const fieldRes = await getCachedDatasetFields(datasetId);
    fields.value = fieldRes.data || [];
    pageOffset.value = 0;
    pageShort.value = false;
    const page = await fetchPage(datasetId, 0);
    if (seq !== loadSeq) return; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（丢弃过期响应）
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 告警项置顶（稳定排序：红点在前，组内保持默认序）
    rows.value = sortAlarmFirst(page.rows);
    pageShort.value = page.rows.length < PAGE_SIZE;
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 真总数：chart/data 首页回传同口径 COUNT（后端统计）；null 时回退已加载数
    statAlarm.value = null;
    if (page.total != null) totalCount.value = Number(page.total);
    resolveAlarmTotal(datasetId, seq);
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    rows.value = [];
    console.error('[TerminalOverviewBlock] load failed', e);
  } finally {
    loading.value = false;
  }
};
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 触底冷却：贴底锚定追加后再触发 scroll 会连击翻页（须用户再滚动才加载下一页）
let lastLoadMoreAt = 0;
const loadMore = async () => {
  if (loading.value || keyword.value.trim() || noMore.value) return;
  if (Date.now() - lastLoadMoreAt < 400) return;
  lastLoadMoreAt = Date.now();
  const seq = ++loadSeq;
  const datasetId = props.comp?.props?.datasetId;
  if (!datasetId) return;
  loading.value = true;
  try {
    const offset = rows.value.length;
    const page = await fetchPage(datasetId, offset);
    if (seq !== loadSeq) return;
    // 服务端 ORDER BY 非稳定时 OFFSET 翻页可能重复，按行键去重
    const seen = new Set(rows.value.map((r, i) => rowKey(r, i)));
    const fresh = page.rows.filter((r, i) => !seen.has(rowKey(r, offset + i)));
    rows.value = sortAlarmFirst(rows.value.concat(fresh));
    pageShort.value = page.rows.length < PAGE_SIZE;
    if (pageShort.value && totalCount.value == null) totalCount.value = rows.value.length;
    //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 贴底回退 80px：贴底锚定下滚轮不再产生 scroll 事件会卡死翻页
    await nextTick();
    const el = listEl.value;
    if (el && el.scrollHeight - el.scrollTop - el.clientHeight < 60)
      el.scrollTop = el.scrollHeight - el.clientHeight - 80;
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    console.error('[TerminalOverviewBlock] load more failed', e);
  } finally {
    loading.value = false;
  }
};
const onListScroll = e => {
  const el = e.target;
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - 60) loadMore();
};
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 贴底滚轮兜底：已贴底时滚轮不再产生 scroll 事件会卡死翻页，wheel 直接触发下一页（守卫在 loadMore 内）
const onWheelDown = e => {
  if (e.deltaY <= 0) return;
  const el = e.target;
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - 60) loadMore();
};

onMounted(loadRows);
//@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（过滤条件变化触发重载）
watch(() => [props.comp?.props?.datasetId, props.panelFilters], loadRows);
</script>

<style scoped>
.terminal-overview {
  height: 100%;
  min-width: 0;
  box-sizing: border-box;
  padding: calc(14px * var(--comp-adj, 1)) calc(18px * var(--comp-adj, 1));
  background: #fff;
  border: 1px solid #d9dee7;
  border-radius: 12px;
  color: #30343b;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: Arial, 'Microsoft YaHei', sans-serif;
}
.overview-header {
  height: calc(40px * var(--comp-adj, 1));
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-left: calc(6px * var(--comp-adj, 1));
  font-size: calc(24px * var(--comp-adj, 1));
}
.overview-header strong {
  font-weight: 700;
}
.overview-total {
  padding: calc(6px * var(--comp-adj, 1)) calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 7px;
  background: #fafbfc;
  font-size: calc(19px * var(--comp-adj, 1));
  white-space: nowrap;
}
.overview-content {
  display: grid;
  grid-template-columns: minmax(150px, 36%) minmax(0, 1fr);
  gap: calc(18px * var(--comp-adj, 1));
  flex: 1;
  min-height: 0;
  margin-top: calc(16px * var(--comp-adj, 1));
}
.terminal-list {
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 8px;
}
.terminal-search {
  height: calc(38px * var(--comp-adj, 1));
  flex: none;
  display: flex;
  align-items: center;
  gap: calc(8px * var(--comp-adj, 1));
  padding: 0 calc(11px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 7px;
  color: #8893a2;
}
.terminal-search span {
  font-size: calc(26px * var(--comp-adj, 1));
}
.terminal-search input {
  width: 100%;
  border: 0;
  outline: 0;
  font-size: calc(18px * var(--comp-adj, 1));
  color: #30343b;
}
.terminal-items {
  overflow: auto;
  margin-top: calc(10px * var(--comp-adj, 1));
}
.terminal-item {
  width: 100%;
  min-height: calc(44px * var(--comp-adj, 1));
  padding: calc(9px * var(--comp-adj, 1)) calc(10px * var(--comp-adj, 1));
  border: 0;
  border-radius: 6px;
  background: transparent;
  display: flex;
  align-items: center;
  justify-content: space-between;
  text-align: left;
  color: #30343b;
  font-size: calc(19px * var(--comp-adj, 1));
  cursor: pointer;
}
.terminal-item.active {
  background: #e9ebef;
  font-weight: 600;
}
.terminal-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.alarm-dot {
  width: calc(8px * var(--comp-adj, 1));
  height: calc(8px * var(--comp-adj, 1));
  flex: none;
  border-radius: 50%;
  background: #e64646;
  margin-left: calc(8px * var(--comp-adj, 1));
}
.terminal-empty {
  padding: calc(16px * var(--comp-adj, 1)) calc(6px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(18px * var(--comp-adj, 1));
}
.terminal-more {
  padding: calc(10px * var(--comp-adj, 1)) calc(8px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(17px * var(--comp-adj, 1));
}
.terminal-detail {
  min-width: 0;
  padding: calc(6px * var(--comp-adj, 1)) 0;
  overflow: hidden;
}
.detail-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: calc(8px * var(--comp-adj, 1));
  margin: calc(4px * var(--comp-adj, 1)) 0 calc(16px * var(--comp-adj, 1));
  font-size: calc(23px * var(--comp-adj, 1));
}
.metric-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: calc(12px * var(--comp-adj, 1));
}
.metric-card {
  position: relative;
  min-height: calc(78px * var(--comp-adj, 1));
  padding: calc(14px * var(--comp-adj, 1)) calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 8px;
  background: #f8f9fb;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.metric-label {
  font-size: calc(18px * var(--comp-adj, 1));
}
.metric-card strong {
  font-size: calc(23px * var(--comp-adj, 1));
}
.metric-icon {
  position: absolute;
  right: calc(10px * var(--comp-adj, 1));
  top: calc(10px * var(--comp-adj, 1));
  width: calc(29px * var(--comp-adj, 1));
  height: calc(29px * var(--comp-adj, 1));
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #fff;
  font-weight: 700;
}
.metric-icon.fault {
  background: #ff914d;
}
.metric-icon.inspection {
  background: #0aa77c;
}
.detail-rows {
  margin-top: calc(14px * var(--comp-adj, 1));
}
.detail-row {
  height: calc(36px * var(--comp-adj, 1));
  display: grid;
  grid-template-columns: minmax(100px, 34%) minmax(0, 1fr);
  align-items: center;
  gap: calc(8px * var(--comp-adj, 1));
  font-size: calc(18px * var(--comp-adj, 1));
}
.detail-label {
  display: flex;
  align-items: center;
  gap: calc(8px * var(--comp-adj, 1));
  white-space: nowrap;
}
.detail-label i {
  width: calc(20px * var(--comp-adj, 1));
  color: #778391;
  font-style: normal;
  text-align: center;
  font-size: calc(21px * var(--comp-adj, 1));
}
.detail-value {
  text-align: right;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.detail-placeholder {
  height: 100%;
  display: grid;
  place-items: center;
  color: #929ba8;
  font-size: calc(19px * var(--comp-adj, 1));
}
.compact {
  padding: calc(12px * var(--comp-adj, 1)) calc(14px * var(--comp-adj, 1));
}
.compact .overview-header {
  height: calc(33px * var(--comp-adj, 1));
  font-size: calc(21px * var(--comp-adj, 1));
}
.compact .overview-total {
  padding: calc(4px * var(--comp-adj, 1)) calc(8px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
.compact .overview-content {
  gap: calc(12px * var(--comp-adj, 1));
  margin-top: calc(12px * var(--comp-adj, 1));
}
.compact .terminal-item {
  min-height: calc(36px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
.compact .terminal-list {
  padding: calc(9px * var(--comp-adj, 1));
}
.compact .terminal-search {
  height: calc(33px * var(--comp-adj, 1));
}
.compact .detail-heading {
  font-size: calc(20px * var(--comp-adj, 1));
  margin-bottom: calc(12px * var(--comp-adj, 1));
}
.compact .metric-card {
  min-height: calc(62px * var(--comp-adj, 1));
  padding: calc(10px * var(--comp-adj, 1));
}
.compact .metric-card strong {
  font-size: calc(20px * var(--comp-adj, 1));
}
.compact .metric-label,
.compact .detail-row {
  font-size: calc(16px * var(--comp-adj, 1));
}
.compact .detail-row {
  height: calc(30px * var(--comp-adj, 1));
}
.compact .metric-icon {
  width: calc(24px * var(--comp-adj, 1));
  height: calc(24px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
</style>
