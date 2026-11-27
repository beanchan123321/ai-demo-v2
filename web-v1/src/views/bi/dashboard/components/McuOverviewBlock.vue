<!--AI-GEN:2026-11-17 [MOD] by [GLM] CHB - MCU概览左侧列表项移除「资源使用率」chip（详情标题旁保留），列表仅保留告警红点-->
<template>
  <div class="mcu-overview" :class="{ compact: rows.length > 0 }" :style="{ '--comp-adj': fontAdj }">
    <header class="overview-header">
      <strong>{{ props.comp.props.title || 'MCU概览' }}</strong>
      <span class="overview-total"
        >告警/总数：{{ statAlarm ?? alarmedDeviceCount }}/{{ totalDisplay
        }}{{ !noMore && rows.length && totalCount == null ? '+' : '' }}</span
      >
    </header>
    <div class="overview-content">
      <aside class="mcu-list">
        <label class="mcu-search">
          <span>⌕</span>
          <input v-model="keyword" placeholder="请输入MCU名称" />
        </label>
        <div class="mcu-items" ref="listEl" @scroll="onListScroll" @wheel.passive="onWheelDown">
          <button
            v-for="row in renderRows"
            :key="rowKey(row, indexOfRow(row))"
            type="button"
            :class="['mcu-item', { active: selectedIndex === indexOfRow(row) }]"
            @click="selectedIndex = indexOfRow(row)"
          >
            <span class="mcu-name">{{ displayName(row) }}</span>
            <span v-if="hasAlarm(row)" class="mcu-meta">
              <i class="alarm-dot" />
            </span>
          </button>
          <div v-if="!renderRows.length" class="mcu-empty">{{ loading ? '正在加载MCU信息…' : '暂无MCU数据' }}</div>
          <div v-else-if="!keyword && !noMore" class="mcu-more">
            已加载 {{ rows.length }}/{{ totalDisplay }}，滚动加载更多
          </div>
        </div>
      </aside>
      <section class="mcu-detail">
        <template v-if="selectedMcu">
          <div class="detail-heading">
            <strong>{{ displayName(selectedMcu) }}</strong>
            <!--@AI-GEN:2026-11-12 [NEW] by [GLM] CHB MCU名称右侧展示资源使用率（使用方数/总方数）-->
            <span class="detail-rate">资源使用率：{{ usageRate(selectedMcu) }}</span>
          </div>
          <div class="metric-row">
            <div class="metric-card">
              <span class="metric-icon fault">!</span>
              <span class="metric-label">未处理故障</span>
              <strong
                >{{
                  valueOf(selectedMcu, [
                    'fault_count',
                    'unhandled_fault_count',
                    'inspection_fault_unresolved_total',
                    '未处理故障'
                  ]) || 0
                }}个</strong
              >
            </div>
            <div class="metric-card">
              <span class="metric-icon inspection">◷</span>
              <span class="metric-label">未巡检时长</span>
              <strong>{{ inspectionDuration(selectedMcu) }}</strong>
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
        <div v-else class="detail-placeholder">{{ loading ? '正在加载MCU信息…' : '请选择MCU' }}</div>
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

const findField = (row, candidates) => {
  const keys = Object.keys(row || {});
  const direct = candidates.find(name => keys.includes(name));
  if (direct) return row[direct];
  const key = keys.find(k => candidates.some(name => k.toLowerCase() === name.toLowerCase()));
  return key ? row[key] : '';
};
const valueOf = (row, candidates) => findField(row, candidates);
const displayName = row =>
  String(valueOf(row, ['name', 'mcu_name', 'mcuName', 'display_name', 'MCU名称', '名称']) || '未命名MCU');
//@AI-GEN:2026-11-12 [NEW] by [GLM] CHB MCU资源使用率=使用方数/总方数；数据集缺少使用方数时为 null，前端显示「—」（不显示 0）
const USED_QUANTITY_FIELDS = [
  'used_quantity',
  'usedQuantity',
  'used_parties',
  'usedPartyCount',
  'used_party_count',
  '使用方数'
];
const TOTAL_QUANTITY_FIELDS = [
  'auth_quantity',
  'authQuantity',
  'authorized_quantity',
  'total_quantity',
  'totalQuantity',
  'total_parties',
  'license_count',
  '授权数量',
  '总方数'
];
const quantityOf = (row, candidates) => {
  const raw = valueOf(row, candidates);
  if (raw === '' || raw == null) return null;
  const num = Number(raw);
  return Number.isFinite(num) ? num : null;
};
const displayQuantity = value => (value == null ? '—' : value);
const usageRate = row =>
  `${displayQuantity(quantityOf(row, USED_QUANTITY_FIELDS))}/${displayQuantity(quantityOf(row, TOTAL_QUANTITY_FIELDS))}`;
const rowKey = (row, index) => String(valueOf(row, ['id', 'mcu_id', 'mcuId']) || index);
const indexOfRow = row => rows.value.indexOf(row);
const hasAlarm = row => faultCountFor(row) > 0;
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 告警行置顶稳定排序（保持默认次序不变）
const sortAlarmFirst = list => [...list].sort((a, b) => (hasAlarm(b) ? 1 : 0) - (hasAlarm(a) ? 1 : 0));
// 未处理故障数：数据集字段为 fault_count
const faultCountFor = row =>
  Number(
    valueOf(row, ['fault_count', 'unhandled_fault_count', 'inspection_fault_unresolved_total', '告警数', '告警']) || 0
  );
// 顶部 告警/总数：有未处理故障的设备数量 / 设备总数量
const alarmedDeviceCount = computed(() => rows.value.filter(hasAlarm).length);
const filteredRows = computed(() => {
  const query = keyword.value.trim().toLowerCase();
  return query ? rows.value.filter(row => displayName(row).toLowerCase().includes(query)) : rows.value;
});
const selectedMcu = computed(() => rows.value[selectedIndex.value] || filteredRows.value[0] || null);
const inspectionDuration = row => {
  // 手动/自动巡检取更近的一次（时间较新者）
  const times = ['last_manual_inspection_time', 'last_auto_inspection_time', 'lastInspectionTime', '最近巡检时间']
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
  const row = selectedMcu.value || {};
  return [
    { icon: 'Ⓘ', label: 'IP地址', value: valueOf(row, ['ip_address', 'ipAddress', 'IP地址']) },
    { icon: '⌂', label: '所属单位', value: valueOf(row, ['org_name', 'orgName', 'organization_name', '所属单位']) },
    { icon: '▤', label: '所属平台', value: valueOf(row, ['platform_name', 'platformName', '平台名称', '所属平台']) },
    {
      icon: '▣',
      label: '品牌型号',
      value: [
        valueOf(row, ['device_brand_name', 'device_brand', 'deviceBrand', '品牌']),
        valueOf(row, ['device_mode', 'deviceMode', 'model', '型号'])
      ]
        .filter(Boolean)
        .join('-')
    }
  ];
});

let loadSeq = 0; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-08 [MOD] by [GLM] CHB - 首屏分页 100 条+触底增量+字段白名单投影（原 getChartDataPaged 全量拉取，SM4 加密响应体过大）
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 首屏50条（SM4加密响应体随页增大线性膨胀，50条兼顾信息量与解密耗时）
const PAGE_SIZE = 50;
const totalCount = ref(null);
const pageShort = ref(false);
const listEl = ref(null);
const noMore = computed(() => pageShort.value || (totalCount.value != null && rows.value.length >= totalCount.value));
const totalDisplay = computed(() => totalCount.value ?? rows.value.length);
const renderRows = computed(() => filteredRows.value.slice(0, 1000)); //@AI-GEN:2026-11-08 [NEW] by [GLM] CHB DOM 渲染上限
// 字段白名单：组件展示仅依赖以下列，xAxis 按需投影
const FIELD_WHITELIST = new Set([
  'name',
  'mcu_name',
  'mcuName',
  'display_name',
  'id',
  'mcu_id',
  'mcuId',
  'fault_count',
  'unhandled_fault_count',
  'inspection_fault_unresolved_total',
  '告警数',
  '告警',
  'last_manual_inspection_time',
  'last_auto_inspection_time',
  'lastInspectionTime',
  '最近巡检时间',
  'inspection_duration',
  'inspectionDuration',
  'uninspected_duration',
  'ip_address',
  'ipAddress',
  'IP地址',
  'org_name',
  'orgName',
  'organization_name',
  'platform_name',
  'platformName',
  'device_brand_name',
  'device_brand',
  'deviceBrand',
  '品牌',
  'device_mode',
  'deviceMode',
  'model',
  '型号',
  'used_quantity',
  'usedQuantity',
  'used_parties',
  'usedPartyCount',
  'used_party_count',
  '使用方数',
  'auth_quantity',
  'authQuantity',
  'authorized_quantity',
  'total_quantity',
  'totalQuantity',
  'total_parties',
  'license_count',
  '授权数量',
  '总方数'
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
  // 未处理故障数是指标字段（groupType=q），需一并查询才有值
  //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 资源使用率的 使用方数/总方数 同为度量字段，需一并塞进 xAxis 才有值
  // 静态常量集合改 Set.has（Sonar S7776）
  const quotaNames = new Set([
    'fault_count',
    'unhandled_fault_count',
    'inspection_fault_unresolved_total',
    'used_quantity',
    'usedQuantity',
    'used_parties',
    'usedPartyCount',
    'used_party_count',
    '使用方数',
    'auth_quantity',
    'authQuantity',
    'authorized_quantity',
    'total_quantity',
    'totalQuantity',
    'total_parties',
    'license_count',
    '授权数量',
    '总方数'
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
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 分子全量口径：同数据集过滤"故障数>0"走服务端 COUNT（后端 table-normal 真实总数），失败回退按已加载行统计
const statAlarm = ref(null);
// 静态常量集合改 Set.has（Sonar S7776）
const ALARM_FIELDS = new Set(['fault_count', 'unhandled_fault_count', 'inspection_fault_unresolved_total']);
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
    console.error('[McuOverviewBlock] alarm total failed', e);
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
    pageShort.value = false;
    const page = await fetchPage(datasetId, 0);
    if (seq !== loadSeq) return; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（丢弃过期响应，防过滤覆盖竞态）
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 告警项置顶（稳定排序）
    rows.value = sortAlarmFirst(page.rows);
    pageShort.value = page.rows.length < PAGE_SIZE;
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 真总数：chart/data 首页回传同口径 COUNT（后端统计）；null 时回退已加载数
    statAlarm.value = null;
    if (page.total != null) totalCount.value = Number(page.total);
    resolveAlarmTotal(datasetId, seq);
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    rows.value = [];
    console.error('[McuOverviewBlock] load failed', e);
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
    const seen = new Set(rows.value.map((r, i) => rowKey(r, i)));
    const fresh = page.rows.filter((r, i) => !seen.has(rowKey(r, offset + i)));
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 追加后重排，告警项保持置顶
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
    console.error('[McuOverviewBlock] load more failed', e);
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
.mcu-overview {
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
.mcu-list {
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 8px;
}
.mcu-search {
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
.mcu-search span {
  font-size: calc(26px * var(--comp-adj, 1));
}
.mcu-search input {
  width: 100%;
  border: 0;
  outline: 0;
  font-size: calc(18px * var(--comp-adj, 1));
  color: #30343b;
}
.mcu-items {
  overflow: auto;
  margin-top: calc(10px * var(--comp-adj, 1));
}
.mcu-item {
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
.mcu-item.active {
  background: #e9ebef;
  font-weight: 600;
}
.mcu-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mcu-meta {
  display: flex;
  align-items: center;
  flex: none;
  margin-left: calc(6px * var(--comp-adj, 1));
}
.alarm-dot {
  width: calc(8px * var(--comp-adj, 1));
  height: calc(8px * var(--comp-adj, 1));
  flex: none;
  border-radius: 50%;
  background: #e64646;
  margin-left: calc(8px * var(--comp-adj, 1));
}
.mcu-empty {
  padding: calc(16px * var(--comp-adj, 1)) calc(6px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(18px * var(--comp-adj, 1));
}
.mcu-more {
  padding: calc(10px * var(--comp-adj, 1)) calc(8px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(17px * var(--comp-adj, 1));
}
.mcu-detail {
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
.detail-rate {
  flex: none;
  color: #5f6b7a;
  font-size: calc(17px * var(--comp-adj, 1));
  font-weight: 400;
  white-space: nowrap;
  border: 1px solid #dfe3eb;
  border-radius: calc(6px * var(--comp-adj, 1));
  background: #fafbfc;
  padding: calc(3px * var(--comp-adj, 1)) calc(10px * var(--comp-adj, 1));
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
.compact .mcu-item {
  min-height: calc(36px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
.compact .detail-rate {
  font-size: calc(15px * var(--comp-adj, 1));
}
.compact .mcu-list {
  padding: calc(9px * var(--comp-adj, 1));
}
.compact .mcu-search {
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
