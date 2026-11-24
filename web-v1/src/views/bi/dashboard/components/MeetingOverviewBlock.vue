<!--AI-GEN:2026-10-21 [NEW] by [GLM] CHB-->
<!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（大屏会议组件：会议清单+会议详情+视频区，默认数据集=会议概览）-->
<template>
  <div class="meeting-overview" :class="{ compact: rows.length > 0 }" :style="{ '--comp-adj': fontAdj }">
    <header class="overview-header">
      <span class="overview-title">
        <strong>{{ props.comp.props.title || '会议概览' }}</strong>
        <i class="title-help" title="会议概览">?</i>
      </span>
      <span class="overview-total">进行中/总数：{{ ongoingCount }}/{{ totalCount }}</span>
    </header>
    <div class="overview-content">
      <aside class="meeting-list">
        <label class="meeting-search">
          <span>⌕</span>
          <input v-model="keyword" placeholder="请输入会议名称" />
        </label>
        <div class="meeting-items" ref="listEl" @scroll="onListScroll" @wheel.passive="onWheelDown">
          <button
            v-for="row in visibleRows"
            :key="rowKey(row, indexOfRow(row))"
            type="button"
            :class="['meeting-item', { active: selectedIndex === indexOfRow(row) }]"
            @click="selectedIndex = indexOfRow(row)"
          >
            <span class="meeting-name">{{ displayName(row) }}</span>
            <em v-if="isImportant(row)" class="important-tag">重要</em>
            <i v-if="isOngoing(row)" class="status-dot" title="进行中" />
          </button>
          <div v-if="!keyword && !listNoMore && rows.length" class="meeting-more">
            已加载 {{ rows.length }}/{{ totalDisplay }}，滚动加载更多
          </div>
          <div v-if="!filteredRows.length" class="meeting-empty">
            {{ loading ? '正在加载会议信息…' : '暂无会议数据' }}
          </div>
        </div>
      </aside>
      <section class="meeting-detail">
        <template v-if="selectedMeeting">
          <div class="detail-heading">
            <strong :title="displayName(selectedMeeting)">{{ displayName(selectedMeeting) }}</strong>
            <span class="heading-stats">
              <span v-if="roomStatText(selectedMeeting)" class="head-stat"
                ><el-icon :size="14" color="#5a8ff2"><User /></el-icon>{{ roomStatText(selectedMeeting) }}</span
              >
              <span v-if="durationText(selectedMeeting)" class="head-stat"
                ><el-icon :size="14" color="#5a8ff2"><Clock /></el-icon>{{ durationText(selectedMeeting) }}</span
              >
            </span>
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
          <!--@AI-GEN:2026-11-12 [NEW] by [GLM] CHB 参考会议室组件增加底部画面：数据集图片地址非空显示图片，否则显示默认占位-->
          <div class="screen-panel">
            <img
              v-if="screenImage(selectedMeeting)"
              class="screen-image"
              :src="screenImage(selectedMeeting)"
              alt="会议画面"
              @error="screenImageError = true"
            />
            <template v-else>
              <el-icon :size="46" color="#7ba7e0"><VideoCamera /></el-icon>
              <span class="screen-text">暂无会议画面</span>
            </template>
          </div>
        </template>
        <div v-else class="detail-placeholder">{{ loading ? '正在加载会议信息…' : '请选择会议' }}</div>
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
// 头部统计走聚合查询（不受列表 10000 行截断影响），取不到时回退按已加载行统计
const statTotal = ref(null);
const statOngoing = ref(null);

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
    valueOf(row, [
      'meeting_subject',
      'meetingSubject',
      'subject',
      'meeting_name',
      'meetingName',
      'name',
      'title',
      '会议名称',
      '会议主题'
    ]) || '未命名会议'
  );
const rowKey = (row, index) =>
  String(valueOf(row, ['meeting_id', 'meetingId', 'id', 'meeting_no', 'meetingNo']) || index);
const indexOfRow = row => rows.value.indexOf(row);
// 重要会议：is_important 为数值(1)或布尔/中文标记
const isImportant = row => {
  const v = valueOf(row, ['is_important', 'isImportant', 'important', '是否重要会议', '重要会议']);
  return v === 1 || v === '1' || v === true || v === 'true' || v === '是' || Number(v) === 1;
};
// 状态点：仅进行中的会议显示绿点，其余不显示
const isOngoing = row =>
  String(
    valueOf(row, ['meeting_status_name', 'meetingStatusName', 'status_name', 'status', '会议状态']) || ''
  ).includes('进行中');
const ongoingCount = computed(() => statOngoing.value ?? rows.value.filter(isOngoing).length);
const totalCount = computed(() => statTotal.value ?? rows.value.length);
// 顶部人数：进行中显示 在线/总人数，其他只显示总人数
const roomStatText = row => {
  const total = Number(valueOf(row, ['meeting_room_total', 'meetingRoomTotal', '会场总数']) || 0);
  if (total > 0) {
    if (!isOngoing(row)) return `${total}`;
    const online = Number(valueOf(row, ['meeting_room_online', 'meetingRoomOnline', '在线会场数']) || 0);
    return `${online}/${total}`;
  }
  const attendee = valueOf(row, ['attendee_count', 'attendeeCount', '参会人数']);
  return attendee !== '' && attendee != null ? String(attendee) : '';
};
const parseTime = v => {
  const t = new Date(String(v || '').replace(' ', 'T')).getTime();
  return Number.isNaN(t) ? null : t;
};
const pad2 = n => String(n).padStart(2, '0');
const formatDuration = ms => {
  const total = Math.max(0, Math.floor(ms / 1000));
  return `${pad2(Math.floor(total / 3600))}:${pad2(Math.floor((total % 3600) / 60))}:${pad2(total % 60)}`;
};
// 时长：已结束=实际起止差，进行中=距实际开始的时长，无实际时间按计划时间兜底
const durationText = row => {
  const start =
    parseTime(valueOf(row, ['actual_start_time', 'actualStartTime'])) ??
    parseTime(valueOf(row, ['planned_start_time', 'plannedStartTime', 'start_time', 'startTime']));
  if (!start) return '';
  const end =
    parseTime(valueOf(row, ['actual_end_time', 'actualEndTime'])) ??
    parseTime(valueOf(row, ['planned_end_time', 'plannedEndTime', 'end_time', 'endTime']));
  return formatDuration((end ?? Date.now()) - start);
};
const filteredRows = computed(() => {
  const query = keyword.value.trim().toLowerCase();
  return query ? rows.value.filter(row => displayName(row).toLowerCase().includes(query)) : rows.value;
});
// 数据全量加载不设限，但 DOM 只渲染前 1000 条（3.9 万节点会让编辑器卡顿、保存快照卡死）
const RENDER_LIMIT = 1000;
const visibleRows = computed(() => filteredRows.value.slice(0, RENDER_LIMIT));
const selectedMeeting = computed(() => rows.value[selectedIndex.value] || filteredRows.value[0] || null);
//@AI-GEN:2026-11-12 [NEW] by [GLM] CHB 会议画面图片：数据集图片地址为空时回落默认「暂无会议画面」占位，加载失败同样回落
const IMAGE_URL_FIELDS = [
  'image_url',
  'img_url',
  'picture_url',
  'photo_url',
  'meeting_image_url',
  'meetingImageUrl',
  'room_image_url',
  'roomImageUrl',
  '图片地址',
  '会议图片',
  '画面地址',
  '图片'
];
const screenImageError = ref(false);
const screenImage = row => {
  if (screenImageError.value) return '';
  const raw = valueOf(row, IMAGE_URL_FIELDS);
  return raw == null ? '' : String(raw).trim();
};
watch(
  () => selectedMeeting.value,
  () => {
    screenImageError.value = false;
  }
);
// 会议时间展示为 yyyy-MM-dd HH:mm（接口返回 2026-09-07T14:00:00 之类）
const formatDateTime = v => {
  const m = String(v || '')
    .trim()
    .match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/);
  return m
    ? `${m[1]} ${m[2]}`
    : String(v || '')
        .replace('T', ' ')
        .trim();
};
const formatRange = (start, end) => {
  const s = formatDateTime(start);
  if (!s) return '';
  const e = formatDateTime(end);
  return e ? `${s} 至 ${e}` : s;
};
const detailItems = computed(() => {
  const row = selectedMeeting.value || {};
  return [
    { icon: '№', label: '会议号', value: valueOf(row, ['meeting_no', 'meetingNo', '会议号', '会议编号']) },
    {
      icon: '◷',
      label: '会议时间',
      value: formatRange(
        valueOf(row, ['planned_start_time', 'plannedStartTime', 'start_time', 'startTime']) ||
          valueOf(row, ['actual_start_time', 'actualStartTime']),
        valueOf(row, ['planned_end_time', 'plannedEndTime', 'end_time', 'endTime']) ||
          valueOf(row, ['actual_end_time', 'actualEndTime'])
      )
    },
    {
      icon: '⌂',
      label: '会议室',
      value: valueOf(row, ['main_room_name', 'mainRoomName', 'room_name', 'roomName', '会议室', '会议室名称'])
    },
    {
      icon: '⌁',
      label: '网络类型',
      value: networkLabel(
        valueOf(row, [
          'meeting_network_type_name',
          'network_type_name',
          'meeting_network_type',
          'network_type',
          'networkType',
          '网络类型'
        ])
      )
    },
    {
      icon: '▣',
      label: '所属平台',
      value: valueOf(row, ['meeting_platform_name', 'platform_name', 'platformName', '所属平台'])
    },
    { icon: '⊕', label: '是否重要会议', value: isImportant(row) ? '是' : '否' }
  ];
});
// 网络类型：数据集已是中文名则原样显示，裸代码(1/2/3)按终端组件同一字典映射
const networkLabel = v => ({ 1: '数据网', 2: '专线', 3: '资源池' })[v] || v || '';

// 头部「进行中/总数」：SQL/db 型数据集的图表查询都会忽略聚合轴返回原始行，
// 所以总数走数据集预览接口（服务端 COUNT 包裹拿全量真实总数），
// 进行中走带状态过滤的图表查询取行数；任一失败时回退按已加载行统计。
// 进行中的行会合并进列表头部——主列表被 10000 行截断时进行中会议也可能不在其中。
const ongoingRows = ref([]);
// 会议列表按最新的会议时间倒序（新会议在前）
const startTimeOf = row =>
  String(
    valueOf(row, ['planned_start_time', 'plannedStartTime', 'start_time', 'startTime']) ||
      valueOf(row, ['actual_start_time', 'actualStartTime']) ||
      ''
  );
const sortRowsByTimeDesc = () => {
  if (!rows.value.length) return;
  //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 高亮行（进行中绿点/重要红标）稳定置顶，组内保持会议时间倒序
  const rank = row => (isOngoing(row) || isImportant(row) ? 1 : 0);
  rows.value = [...rows.value].sort((a, b) => rank(b) - rank(a) || startTimeOf(b).localeCompare(startTimeOf(a)));
};
const mergeOngoingRows = () => {
  if (!ongoingRows.value.length || !rows.value.length) return;
  const keyOf = row => String(valueOf(row, ['meeting_id', 'meetingId', 'id']) ?? '');
  const keys = new Set(rows.value.map(keyOf));
  const extra = ongoingRows.value.filter(r => !keys.has(keyOf(r)));
  if (extra.length) rows.value = [...extra, ...rows.value];
};
//@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（统计支持面板过滤：有过滤时与列表同口径计数，无过滤保持全量）
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 真总数不再走 dataset/preview：列表接口首页已回传同口径 COUNT；
// 进行中计数直接取该过滤查询的 total（服务端真实计数，200 行仅用于合并进列表展示），失败回退按行数
const loadCountStats = async (datasetId, filters = []) => {
  const statsSeq = ++statsLoadSeq; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（统计同守卫）
  statTotal.value = null;
  statOngoing.value = null;
  // 函数内一次性常量集合改 Set.has（Sonar S7776）
  const names = new Set(fields.value.map(f => f.originName || f.name));
  const statusField = ['meeting_status_name', 'meetingStatusName', 'status_name', 'status'].find(n =>
    names.has(n)
  );
  if (!statusField) return;
  const activeFilters = Array.isArray(filters) ? filters : [];
  try {
    const res = await getChartData(
      {
        panelId: props.panelId,
        tableId: datasetId,
        type: 'table-normal',
        xAxis: '[]',
        yAxis: '[]',
        customFilter: JSON.stringify([{ originName: statusField, operator: '=', value: '进行中' }, ...activeFilters]),
        resultCount: 200
      },
      { timeout: 60000 }
    );
    if (statsSeq !== statsLoadSeq) return; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
    ongoingRows.value = res.data?.rows || [];
    statOngoing.value = res.data?.total != null ? Number(res.data.total) : ongoingRows.value.length;
    mergeOngoingRows();
  } catch (e) {
    console.error('[MeetingOverviewBlock] ongoing count failed', e);
  }
};

let rowsLoadSeq = 0; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（丢弃过期响应，防过滤覆盖竞态）
let statsLoadSeq = 0;
//@AI-GEN:2026-11-08 [MOD] by [GLM] CHB - 首屏分页 100 条（原 limit 默认 200 单发）+触底增量+字段白名单投影
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 首屏50条（SM4加密响应体随页增大线性膨胀，50条兼顾信息量与解密耗时）
const PAGE_SIZE = 50;
const listNoMore = ref(false);
const listEl = ref(null);
const totalDisplay = computed(() => statTotal.value ?? rows.value.length);
// 字段白名单：组件展示仅依赖以下列，xAxis 按需投影（SM4 加密体积随字段数线性膨胀）
const FIELD_WHITELIST = new Set([
  'meeting_subject',
  'meetingSubject',
  'subject',
  'meeting_name',
  'meetingName',
  'name',
  'title',
  '会议名称',
  '会议主题',
  'meeting_id',
  'meetingId',
  'meeting_no',
  'meetingNo',
  'is_important',
  'isImportant',
  'important',
  '是否重要会议',
  '重要会议',
  'meeting_status_name',
  'meetingStatusName',
  'status_name',
  'status',
  '会议状态',
  'meeting_room_total',
  'meetingRoomTotal',
  '会场总数',
  'meeting_room_online',
  'meetingRoomOnline',
  '在线会场数',
  'attendee_count',
  'attendeeCount',
  '参会人数',
  'actual_start_time',
  'actualStartTime',
  'planned_start_time',
  'plannedStartTime',
  'start_time',
  'startTime',
  'actual_end_time',
  'actualEndTime',
  'planned_end_time',
  'plannedEndTime',
  'end_time',
  'endTime',
  'image_url',
  'img_url',
  'picture_url',
  'photo_url',
  'meeting_image_url',
  'meetingImageUrl',
  'room_image_url',
  'roomImageUrl',
  '图片地址',
  '会议图片',
  '画面地址',
  '图片',
  'org_name',
  'orgName'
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
  // is_important/attendee_count/meeting_room_total/meeting_room_online/meeting_id 是指标字段（groupType=q），需一并查询才有值
  // 静态常量集合改 Set.has（Sonar S7776）
  const quotaNames = new Set(['meeting_id', 'attendee_count', 'is_important', 'meeting_room_total', 'meeting_room_online']);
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
const loadRows = async () => {
  const seq = ++rowsLoadSeq;
  const datasetId = props.comp?.props?.datasetId;
  if (!datasetId) {
    rows.value = [];
    fields.value = [];
    listNoMore.value = false;
    return;
  }
  loading.value = true;
  try {
    const fieldRes = await getCachedDatasetFields(datasetId);
    fields.value = fieldRes.data || [];
    loadCountStats(datasetId, props.panelFilters); //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（统计随过滤口径）
    // 数据集可任意绑定（如带过滤条件的派生数据集），字段不匹配时展示占位而不是报错
    const dims = buildDimensions();
    if (!dims.length) {
      rows.value = [];
      return;
    }
    // 首屏固定 50 条（触底增量加载，见 loadMore）；属性面板「数据条数」已废弃，不再覆盖默认值
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 首屏强制 50，忽略存量面板 limit=200 配置
    const resultCount = PAGE_SIZE;
    //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（注入面板过滤条件）
    const panelFilters = Array.isArray(props.panelFilters) ? props.panelFilters : [];
    const dataRes = await getChartData(
      {
        panelId: props.panelId,
        tableId: datasetId,
        type: 'table-normal',
        xAxis: JSON.stringify(dims),
        yAxis: '[]',
        customFilter: panelFilters.length ? JSON.stringify(panelFilters) : undefined,
        resultCount,
        offset: 0
      },
      { timeout: 120000 }
    );
    if (seq !== rowsLoadSeq) return;
    rows.value = Object.freeze(dataRes.data?.rows || []);
    const __d = dataRes.data || {};
    if (__d.total != null) statTotal.value = Number(__d.total);
    listNoMore.value = (__d.rows || []).length < resultCount;
    mergeOngoingRows();
    sortRowsByTimeDesc();
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    rows.value = [];
    console.error('[MeetingOverviewBlock] load failed', e);
  } finally {
    loading.value = false;
  }
};
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 触底冷却：浏览器贴底锚定会在每次追加后再触发 scroll（实测一次触底连拉 8 页），
// 冷却期内忽略触发，锚定事件（追加后 ~150ms 内到达）被拦截后链条即断，下一页须用户再滚动
let lastLoadMoreAt = 0;
const loadMore = async () => {
  if (loading.value || keyword.value.trim() || listNoMore.value) return;
  if (Date.now() - lastLoadMoreAt < 400) return;
  lastLoadMoreAt = Date.now();
  const seq = ++rowsLoadSeq;
  const datasetId = props.comp?.props?.datasetId;
  if (!datasetId) return;
  loading.value = true;
  try {
    const dims = buildDimensions();
    if (!dims.length) return;
    const panelFilters = Array.isArray(props.panelFilters) ? props.panelFilters : [];
    const resultCount = PAGE_SIZE; //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 增量页同样固定 50
    const dataRes = await getChartData(
      {
        panelId: props.panelId,
        tableId: datasetId,
        type: 'table-normal',
        xAxis: JSON.stringify(dims),
        yAxis: '[]',
        customFilter: panelFilters.length ? JSON.stringify(panelFilters) : undefined,
        resultCount,
        offset: rows.value.length
      },
      { timeout: 120000 }
    );
    if (seq !== rowsLoadSeq) return;
    const page = dataRes.data?.rows || [];
    // 服务端 ORDER BY 非稳定时 OFFSET 翻页可能重复，按行键去重
    const seen = new Set(rows.value.map((r, i) => rowKey(r, i)));
    const fresh = page.filter((r, i) => !seen.has(rowKey(r, rows.value.length + i)));
    rows.value = Object.freeze([...rows.value, ...fresh]);
    listNoMore.value = page.length < resultCount;
    mergeOngoingRows();
    sortRowsByTimeDesc();
    //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 贴底回退：浏览器贴底锚定会让滚轮不再产生 scroll 事件（卡死翻页），
    // 追加渲染后若仍贴底则回退 80px，给用户留出触发下一页的滚动距离
    await nextTick();
    const el = listEl.value;
    if (el && el.scrollHeight - el.scrollTop - el.clientHeight < 60)
      el.scrollTop = el.scrollHeight - el.clientHeight - 80;
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    console.error('[MeetingOverviewBlock] load more failed', e);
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
//@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（过滤条件变化触发重载；11-09 移除已废弃的 limit 监听）
watch(() => [props.comp?.props?.datasetId, props.panelFilters], loadRows);
</script>

<style scoped>
.meeting-overview {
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
  font-size: calc(24px * var(--comp-adj, 1));
}
.overview-title {
  display: flex;
  align-items: center;
  gap: calc(8px * var(--comp-adj, 1));
  padding-left: calc(6px * var(--comp-adj, 1));
}
.overview-title strong {
  font-weight: 700;
}
.title-help {
  width: calc(21px * var(--comp-adj, 1));
  height: calc(21px * var(--comp-adj, 1));
  flex: none;
  border: 1px solid #b9c2ce;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #8893a2;
  font-size: calc(17px * var(--comp-adj, 1));
  font-style: normal;
  cursor: help;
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
.meeting-list {
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 8px;
}
.meeting-search {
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
.meeting-search span {
  font-size: calc(26px * var(--comp-adj, 1));
}
.meeting-search input {
  width: 100%;
  border: 0;
  outline: 0;
  font-size: calc(18px * var(--comp-adj, 1));
  color: #30343b;
}
.meeting-items {
  overflow: auto;
  margin-top: calc(10px * var(--comp-adj, 1));
}
.meeting-item {
  width: 100%;
  min-height: calc(44px * var(--comp-adj, 1));
  padding: calc(9px * var(--comp-adj, 1)) calc(10px * var(--comp-adj, 1));
  border: 0;
  border-radius: 6px;
  background: transparent;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  text-align: left;
  color: #30343b;
  font-size: calc(19px * var(--comp-adj, 1));
  cursor: pointer;
}
.meeting-item.active {
  background: #e9ebef;
  font-weight: 600;
}
.meeting-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-right: auto;
}
.important-tag {
  flex: none;
  margin-left: calc(10px * var(--comp-adj, 1));
  color: #e64646;
  font-size: calc(17px * var(--comp-adj, 1));
  font-style: normal;
  font-weight: 400;
}
.status-dot {
  width: calc(8px * var(--comp-adj, 1));
  height: calc(8px * var(--comp-adj, 1));
  flex: none;
  border-radius: 50%;
  background: #0aa77c;
  margin-left: calc(8px * var(--comp-adj, 1));
}
.meeting-empty {
  padding: calc(16px * var(--comp-adj, 1)) calc(6px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(18px * var(--comp-adj, 1));
}
.meeting-more {
  padding: calc(10px * var(--comp-adj, 1)) calc(8px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(17px * var(--comp-adj, 1));
}
.meeting-detail {
  min-width: 0;
  padding: calc(6px * var(--comp-adj, 1)) 0 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.detail-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: calc(8px * var(--comp-adj, 1));
  margin: calc(4px * var(--comp-adj, 1)) 0 calc(16px * var(--comp-adj, 1));
  font-size: calc(23px * var(--comp-adj, 1));
}
.detail-heading strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.heading-stats {
  flex: none;
  display: flex;
  align-items: center;
  gap: calc(14px * var(--comp-adj, 1));
  font-size: calc(20px * var(--comp-adj, 1));
  font-weight: 400;
  color: #30343b;
}
.head-stat {
  display: flex;
  align-items: center;
  gap: calc(5px * var(--comp-adj, 1));
  white-space: nowrap;
}
.detail-rows {
  flex: none;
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
  font-size: calc(20px * var(--comp-adj, 1));
}
.detail-value {
  text-align: right;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.screen-panel {
  flex: 1;
  min-height: calc(110px * var(--comp-adj, 1));
  margin-top: calc(12px * var(--comp-adj, 1));
  border-radius: 10px;
  background: #eef1f5;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: calc(10px * var(--comp-adj, 1));
  overflow: hidden;
  position: relative;
}
.screen-image {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.screen-text {
  color: #8b97a6;
  font-size: calc(19px * var(--comp-adj, 1));
}
.detail-placeholder {
  flex: 1;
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
.compact .meeting-item {
  min-height: calc(36px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
.compact .meeting-list {
  padding: calc(9px * var(--comp-adj, 1));
}
.compact .meeting-search {
  height: calc(33px * var(--comp-adj, 1));
}
.compact .detail-heading {
  font-size: calc(20px * var(--comp-adj, 1));
  margin-bottom: calc(12px * var(--comp-adj, 1));
}
.compact .heading-stats {
  font-size: calc(18px * var(--comp-adj, 1));
  gap: calc(12px * var(--comp-adj, 1));
}
.compact .detail-row {
  height: calc(30px * var(--comp-adj, 1));
  font-size: calc(16px * var(--comp-adj, 1));
}
.compact .screen-panel {
  min-height: calc(90px * var(--comp-adj, 1));
  margin-top: calc(10px * var(--comp-adj, 1));
}
.compact .screen-text {
  font-size: calc(17px * var(--comp-adj, 1));
}
</style>
