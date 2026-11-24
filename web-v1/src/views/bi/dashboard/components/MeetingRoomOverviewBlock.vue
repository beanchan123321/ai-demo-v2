<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S7776 常量数组改 Set、S7924 状态文字加深达 4.5:1-->
<!--AI-GEN:2026-10-21 [NEW] by [GLM] CHB-->
<!--AI-GEN:2026-10-20 [NEW] by [GLM] ZR（大屏会议室组件：会议室清单+会议室详情+画面占位，默认数据集=会议室信息）-->
<template>
  <div class="room-overview" :class="{ compact: rows.length > 0 }" :style="{ '--comp-adj': fontAdj }">
    <header class="overview-header">
      <span class="overview-title">
        <strong>{{ props.comp.props.title || '会议室概览' }}</strong>
        <i class="title-help" title="会议室概览">?</i>
      </span>
      <span class="overview-total"
        >占用/总数：{{ statOccupied ?? occupiedCount }}/{{ totalDisplay
        }}{{ !noMore && rows.length && totalCount == null ? '+' : '' }}</span
      >
    </header>
    <div class="overview-content">
      <aside class="room-list">
        <label class="room-search">
          <span>⌕</span>
          <input v-model="keyword" placeholder="请输入会议室名称" />
        </label>
        <div class="room-items" ref="listEl" @scroll="onListScroll" @wheel.passive="onWheelDown">
          <button
            v-for="row in visibleRows"
            :key="rowKey(row, indexOfRow(row))"
            type="button"
            :class="['room-item', { active: selectedIndex === indexOfRow(row) }]"
            @click="selectedIndex = indexOfRow(row)"
          >
            <span class="room-name">{{ displayName(row) }}</span>
            <i v-if="isOccupied(row)" class="occupied-dot" title="占用中" />
          </button>
          <div v-if="!keyword && !noMore && rows.length" class="room-more">
            已加载 {{ rows.length }}/{{ totalDisplay }}，滚动加载更多
          </div>
          <div v-if="!filteredRows.length" class="room-empty">
            {{ loading ? '正在加载会议室信息…' : '暂无会议室数据' }}
          </div>
        </div>
      </aside>
      <section class="room-detail">
        <template v-if="selectedRoom">
          <div class="detail-heading">
            <strong :title="displayName(selectedRoom)">{{ displayName(selectedRoom) }}</strong>
            <span class="room-status" :class="{ busy: isOccupied(selectedRoom) }">
              <i>📹</i>{{ isOccupied(selectedRoom) ? '占用中' : '空闲' }}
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
          <div class="screen-panel">
            <!--@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 画面区支持数据集图片地址：非空显示图片，空/加载失败回落默认占位-->
            <img
              v-if="screenImage(selectedRoom)"
              class="screen-image"
              :src="screenImage(selectedRoom)"
              alt="会议室画面"
              @error="screenImageError = true"
            />
            <template v-else>
              <el-icon :size="46" color="#7ba7e0"><VideoCamera /></el-icon>
              <span class="screen-text">暂无会议画面</span>
            </template>
          </div>
        </template>
        <div v-else class="detail-placeholder">{{ loading ? '正在加载会议室信息…' : '请选择会议室' }}</div>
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
  String(valueOf(row, ['room_name', 'roomName', 'name', '会议室名称', '会议室']) || '未命名会议室');
const rowKey = (row, index) => String(valueOf(row, ['room_id', 'roomId', 'id']) || index);
const indexOfRow = row => rows.value.indexOf(row);
// 占用中 = 会议室有进行中的会议
const isOccupied = row => {
  const v = valueOf(row, ['has_online_meeting', 'hasOnlineMeeting', '占用']);
  return v === 1 || v === '1' || v === true || v === 'true' || Number(v) === 1;
};
const occupiedCount = computed(() => rows.value.filter(isOccupied).length);
const filteredRows = computed(() => {
  const query = keyword.value.trim().toLowerCase();
  return query ? rows.value.filter(row => displayName(row).toLowerCase().includes(query)) : rows.value;
});
// 数据全量加载不设限，但 DOM 只渲染前 1000 条（与会议组件同款，避免编辑器保存快照卡死）
const RENDER_LIMIT = 1000;
const visibleRows = computed(() => filteredRows.value.slice(0, RENDER_LIMIT));
const selectedRoom = computed(() => rows.value[selectedIndex.value] || filteredRows.value[0] || null);
//@AI-GEN:2026-11-12 [NEW] by [GLM] CHB 会议室画面图片：数据集图片地址为空时回落默认「暂无会议画面」占位，加载失败同样回落
const IMAGE_URL_FIELDS = [
  'image_url',
  'img_url',
  'picture_url',
  'photo_url',
  'room_image_url',
  'roomImageUrl',
  'meeting_image_url',
  'meetingImageUrl',
  '图片地址',
  '会议室图片',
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
  () => selectedRoom.value,
  () => {
    screenImageError.value = false;
  }
);
const detailItems = computed(() => {
  const row = selectedRoom.value || {};
  const capacity = valueOf(row, ['room_capacity', 'roomCapacity', 'capacity', '容纳人数']);
  const terminal = String(valueOf(row, ['terminal_names', 'terminalNames', '绑定终端']) || '').trim();
  const meeting = String(valueOf(row, ['ongoing_meeting_subjects', 'ongoingMeetingSubjects', '当前会议']) || '').trim();
  return [
    { icon: '⌖', label: '位置', value: valueOf(row, ['room_location', 'roomLocation', 'location', '位置']) },
    { icon: '☺', label: '容纳人数', value: capacity !== '' && capacity != null ? `${capacity}人` : '' },
    { icon: '⌨', label: '绑定终端', value: terminal },
    { icon: '▶', label: '当前会议', value: meeting || '暂无' }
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
// 字段白名单：组件展示仅依赖以下列，xAxis 按需投影
const FIELD_WHITELIST = new Set([
  'room_name',
  'roomName',
  'name',
  '会议室名称',
  '会议室',
  'room_id',
  'roomId',
  'id',
  'has_online_meeting',
  'hasOnlineMeeting',
  '占用',
  'room_capacity',
  'roomCapacity',
  'capacity',
  '容纳人数',
  'terminal_names',
  'terminalNames',
  '绑定终端',
  'terminal_count',
  'ongoing_meeting_subjects',
  'ongoingMeetingSubjects',
  '当前会议',
  'ongoing_meeting_count',
  'room_location',
  'roomLocation',
  'location',
  '位置',
  'image_url',
  'img_url',
  'picture_url',
  'photo_url',
  'room_image_url',
  'roomImageUrl',
  'meeting_image_url',
  'meetingImageUrl',
  '图片地址',
  '会议室图片',
  '画面地址',
  '图片'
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
  // 占用标记/容量/终端数/会议数是指标字段（groupType=q），需一并查询才有值
  // 静态常量集合改 Set.has（Sonar S7776）
  const quotaNames = new Set(['room_id', 'room_capacity', 'terminal_count', 'ongoing_meeting_count', 'has_online_meeting']);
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
//@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 分子全量口径：同数据集过滤"has_online_meeting=1"走服务端 COUNT（后端 table-normal 真实总数），失败回退按已加载行统计
const statOccupied = ref(null);
const resolveOccupiedTotal = async (datasetId, seq) => {
  try {
    // 函数内一次性常量集合改 Set.has（Sonar S7776）
    const names = new Set(fields.value.map(f => f.originName || f.name));
    const fieldName = ['has_online_meeting', 'hasOnlineMeeting'].find(n => names.has(n));
    if (!fieldName) return;
    const panelFilters = Array.isArray(props.panelFilters) ? props.panelFilters : [];
    const filters = [{ originName: fieldName, operator: '=', value: 1 }, ...panelFilters];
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
    if (seq === loadSeq && res.data?.total != null) statOccupied.value = Number(res.data.total);
  } catch (e) {
    console.error('[MeetingRoomOverviewBlock] occupied total failed', e);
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
    if (seq !== loadSeq) return; //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（丢弃过期响应）
    rows.value = Object.freeze(applyRoomOrder(page.rows));
    pageShort.value = page.rows.length < PAGE_SIZE;
    //@AI-GEN:2026-11-09 [MOD] by [GLM] CHB - 真总数：chart/data 首页回传同口径 COUNT（后端统计）；null 时回退已加载数
    statOccupied.value = null;
    if (page.total != null) totalCount.value = Number(page.total);
    resolveOccupiedTotal(datasetId, seq);
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    rows.value = [];
    console.error('[MeetingRoomOverviewBlock] load failed', e);
  } finally {
    loading.value = false;
  }
};
// 占用中的会议室排在前面，其余保持数据集顺序
const applyRoomOrder = loaded => [...loaded.filter(isOccupied), ...loaded.filter(row => !isOccupied(row))];
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 触底冷却：贴底锚定追加后再触发 scroll 会连击翻页（3212 间会议室会连拉 64 页）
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
    rows.value = Object.freeze(applyRoomOrder([...rows.value, ...fresh]));
    pageShort.value = page.rows.length < PAGE_SIZE;
    if (pageShort.value && totalCount.value == null) totalCount.value = rows.value.length;
    //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB - 贴底回退 80px：贴底锚定下滚轮不再产生 scroll 事件会卡死翻页
    await nextTick();
    const el = listEl.value;
    if (el && el.scrollHeight - el.scrollTop - el.clientHeight < 60)
      el.scrollTop = el.scrollHeight - el.clientHeight - 80;
    selectedIndex.value = Math.min(selectedIndex.value, Math.max(0, rows.value.length - 1));
  } catch (e) {
    console.error('[MeetingRoomOverviewBlock] load more failed', e);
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
.room-overview {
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
.room-list {
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: calc(12px * var(--comp-adj, 1));
  border: 1px solid #dfe3eb;
  border-radius: 8px;
}
.room-search {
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
.room-search span {
  font-size: calc(26px * var(--comp-adj, 1));
}
.room-search input {
  width: 100%;
  border: 0;
  outline: 0;
  font-size: calc(18px * var(--comp-adj, 1));
  color: #30343b;
}
.room-items {
  overflow: auto;
  margin-top: calc(10px * var(--comp-adj, 1));
}
.room-item {
  width: 100%;
  min-height: calc(44px * var(--comp-adj, 1));
  padding: calc(9px * var(--comp-adj, 1)) calc(10px * var(--comp-adj, 1));
  border: 0;
  border-radius: 6px;
  background: transparent;
  display: flex;
  align-items: center;
  text-align: left;
  color: #30343b;
  font-size: calc(19px * var(--comp-adj, 1));
  cursor: pointer;
}
.room-item.active {
  background: #e9ebef;
  font-weight: 600;
}
.room-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-right: auto;
}
.occupied-dot {
  width: calc(8px * var(--comp-adj, 1));
  height: calc(8px * var(--comp-adj, 1));
  flex: none;
  border-radius: 50%;
  background: #0aa77c;
  margin-left: calc(8px * var(--comp-adj, 1));
}
.room-more {
  padding: calc(10px * var(--comp-adj, 1)) calc(8px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(17px * var(--comp-adj, 1));
}
.room-empty {
  padding: calc(16px * var(--comp-adj, 1)) calc(6px * var(--comp-adj, 1));
  text-align: center;
  color: #9aa3af;
  font-size: calc(18px * var(--comp-adj, 1));
}
.room-detail {
  min-width: 0;
  padding: calc(6px * var(--comp-adj, 1)) 0 0;
  display: flex;
  flex-direction: column;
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
.detail-heading strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.room-status {
  flex: none;
  display: flex;
  align-items: center;
  gap: calc(6px * var(--comp-adj, 1));
  padding: calc(4px * var(--comp-adj, 1)) calc(12px * var(--comp-adj, 1));
  border-radius: 7px;
  background: #eef1f5;
  /* @AI-GEN:2026-11-18 [FIX] Sonar S7924：文字加深达 4.5:1 对比度（同色相） */
  color: #5a6474;
  font-size: calc(18px * var(--comp-adj, 1));
  font-weight: 400;
}
.room-status i {
  font-style: normal;
  font-size: calc(17px * var(--comp-adj, 1));
}
.room-status.busy {
  background: #fdf0e7;
  color: #a3511a;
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
  min-height: calc(140px * var(--comp-adj, 1));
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
.compact .room-item {
  min-height: calc(36px * var(--comp-adj, 1));
  font-size: calc(17px * var(--comp-adj, 1));
}
.compact .room-list {
  padding: calc(9px * var(--comp-adj, 1));
}
.compact .room-search {
  height: calc(33px * var(--comp-adj, 1));
}
.compact .detail-heading {
  font-size: calc(20px * var(--comp-adj, 1));
  margin-bottom: calc(12px * var(--comp-adj, 1));
}
.compact .detail-row {
  height: calc(30px * var(--comp-adj, 1));
  font-size: calc(16px * var(--comp-adj, 1));
}
.compact .screen-panel {
  min-height: calc(96px * var(--comp-adj, 1));
  margin-top: calc(10px * var(--comp-adj, 1));
}
.compact .screen-text {
  font-size: calc(17px * var(--comp-adj, 1));
}
</style>
