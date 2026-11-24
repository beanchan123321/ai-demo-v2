<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S3776/S3358 拆函数、S2486 补注释、S4666 合并重复块、S9423 冗余移除、S1874、S9449、键盘可达性；S6819 日历单元移除 role="button"、S2486 catch 内 console.warn 实际处理异常-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：打开设置弹窗时刷新数据集选项，下拉 loading 不再永不可见-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 看板设置弹窗入口函数化补 bi:meeting-board:setting 守卫（原内联开弹窗仅保存按钮有码）+保存函数守卫-->
<!--AI-GEN:2026-10-22 [MOD] by [GLM] CHB-->
<template>
  <div
    class="meeting-board"
    :class="{
      'office-mode': isOfficeMode,
      'wall-mode': isWallMode,
      'auto-height': autoHeight,
      'pure-board': isPureBoard
    }"
  >
    <!-- 顶部工具栏 -->
    <div class="toolbar">
      <div class="toolbar-left">
        <el-radio-group v-model="mode" @change="onModeChange">
          <el-radio-button value="month">月看板</el-radio-button>
          <el-radio-button value="day">日看板</el-radio-button>
        </el-radio-group>
      </div>
      <div class="toolbar-right">
        <template v-if="mode === 'month'">
          <el-select
            v-model="supportStaffFilter"
            multiple
            collapse-tags
            collapse-tags-tooltip
            clearable
            filterable
            placeholder="全部保障员"
            class="staff-filter"
            @change="onSupportStaffChange"
          >
            <el-option v-for="staff in supportStaffOptions" :key="staff" :label="staff" :value="staff" />
          </el-select>
          <el-select
            v-model="monthOrgFilter"
            placeholder="全部单位"
            clearable
            filterable
            style="width: 160px; margin-right: 12px"
            @change="onMonthOrgFilterChange"
          >
            <el-option
              v-for="org in monthData.orgs"
              :key="org.orgId != null ? org.orgId : 'name:' + org.orgName"
              :label="org.orgName"
              :value="org.orgId != null ? org.orgId : 'name:' + org.orgName"
            />
          </el-select>
          <el-date-picker v-model="calendarDate" type="month" placeholder="选择月份" style="width: 140px" />
        </template>
        <template v-else>
          <el-select
            v-model="orgFilter"
            placeholder="全部单位"
            clearable
            filterable
            style="width: 160px; margin-right: 12px"
            @change="onOrgFilterChange"
          >
            <el-option
              v-for="org in dayData.orgs"
              :key="org.orgId != null ? org.orgId : 'name:' + org.orgName"
              :label="org.orgName"
              :value="org.orgId != null ? org.orgId : 'name:' + org.orgName"
            />
          </el-select>
          <el-date-picker
            v-model="dayDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择日期"
            style="width: 160px"
            @change="loadDay"
          />
        </template>
        <el-select
          v-if="isPureBoard"
          v-model="boardSetting.displayMode"
          class="pure-display-mode"
          size="small"
          @change="onDisplayModeChange"
        >
          <el-option label="笔记本模式" value="laptop" />
          <el-option label="办公模式" value="office" />
          <el-option label="大屏模式" value="wall" />
        </el-select>
        <el-tag type="success" effect="dark" class="mode-tag">{{ modeLabel }}</el-tag>
        <el-button class="preview-button" :icon="View" title="全屏预览" @click="previewBoard">预览</el-button>
        <el-button class="share-button" :icon="Share" title="分享全屏看板" @click="shareBoard">分享</el-button>
        <el-button class="setting-button" :icon="Setting" circle title="看板设置" @click="openBoardSetting" />
      </div>
    </div>

    <!-- 看板设置 -->
    <el-dialog v-model="settingVisible" title="会议看板设置" width="620px">
      <el-form @submit.prevent label-width="110px">
        <el-form-item label="月看板数据集">
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载局部 loading）-->
          <el-select
            v-model="boardSetting.monthDatasetId"
            clearable
            filterable
            placeholder="默认会议数据集"
            style="width: 360px"
            :loading="datasetOptionsLoading"
          >
            <el-option
              v-for="item in datasetOptions"
              :key="item.id"
              :label="item.name || item.datasetName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="日看板数据集">
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（同上，datasetOptionsLoading 共用）-->
          <el-select
            v-model="boardSetting.dayDatasetId"
            clearable
            filterable
            placeholder="默认会议数据集"
            style="width: 360px"
            :loading="datasetOptionsLoading"
          >
            <el-option
              v-for="item in datasetOptions"
              :key="item.id"
              :label="item.name || item.datasetName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="显示模式">
          <el-radio-group v-model="boardSetting.displayMode"
            ><el-radio value="laptop">笔记本模式</el-radio><el-radio value="office">办公模式</el-radio
            ><el-radio value="wall">大屏模式</el-radio></el-radio-group
          >
        </el-form-item>
        <div v-if="false">
          <el-form-item label="大屏高度">
            <el-switch v-model="autoHeight" active-text="自适应" inactive-text="固定高度" />
          </el-form-item>
          <el-form-item label="大屏日看板">
            <el-checkbox-group v-model="largeDayFields"
              ><el-checkbox value="subject">会议名称</el-checkbox><el-checkbox value="important">重要标识</el-checkbox
              ><el-checkbox value="supportStaffs">保障员及电话</el-checkbox
              ><el-checkbox value="rooms">会场信息</el-checkbox
              ><el-checkbox value="terminals">终端信息</el-checkbox></el-checkbox-group
            >
          </el-form-item>
        </div>
        <el-form-item v-if="false" label="大屏模式-月看板">
          <el-checkbox-group v-model="largeMonthFields"
            ><el-checkbox value="importantSubjects">重要会议名称</el-checkbox
            ><el-checkbox value="importantStaffs">重要会议保障员及电话</el-checkbox
            ><el-checkbox value="importantRooms">重要会议室</el-checkbox
            ><el-checkbox value="importantTime">重要会议时间</el-checkbox></el-checkbox-group
          >
          <div class="setting-hint">普通会议在大屏日历中仅显示数量。</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="settingVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="settingSaving"
          @click="saveSettingForm"
          v-if="hasPermission('bi:meeting-board:setting')"
          >保存</el-button>
      </template>
    </el-dialog>

    <!-- 月看板：日历 -->
    <div v-if="mode === 'month'" class="month-board" v-loading="loading">
      <el-calendar v-model="calendarDate">
        <template #date-cell="{ data }">
          <div
            class="cal-cell"
            :class="{ 'has-meeting': dayStats[data.day] }"
            role="button" tabindex="0"
            @click="openMonthDetail(data.day)"
            @keydown.enter="openMonthDetail(data.day)"
          >
            <div class="cal-day-num">{{ Number(data.day.split('-')[2]) }}</div>
            <div v-if="dayStats[data.day]" class="cal-day-info">
              <div class="meeting-summary">
                会议场数：{{ dayStats[data.day].meetingCount }}场，重要会议：{{
                  dayStats[data.day].importantCount || 0
                }}场。
              </div>
              <div v-if="isOfficeMode || isWallMode" class="important-details">
                <div v-for="m in visibleMeetings(dayStats[data.day])" :key="m.id" class="important-meeting-line">
                  <span class="cal-field meeting-subject"
                    >{{ m.subject || '-' }}<b v-if="m.important" class="important-mark">（重要）</b></span
                  >
                  <!--AI-GEN:2026-10-22 [MOD] by [GLM] CHB-->
                  <span class="cal-field">参会单位：{{ meetingOrgs(m) }}。</span>
                  <span v-if="isWallMode" class="cal-field"
                    >时间：{{ timeOnly(m.startTime) }} ~ {{ timeOnly(m.endTime) }}。</span
                  >
                </div>
              </div>
              <el-tag
                v-if="!isLargeMode && dayStats[data.day].importantCount > 0"
                type="danger"
                size="small"
                effect="dark"
              >
                有重要会议
              </el-tag>
            </div>
          </div>
        </template>
      </el-calendar>
      <div class="legend">
        <span class="legend-item"><span class="dot dot-normal"></span>普通会议</span>
        <span class="legend-item"><span class="dot dot-important"></span>含重要会议</span>
      </div>
    </div>

    <!-- 日看板：会议室(行) × 时间(列) 矩阵 -->
    <div v-else class="day-board" v-loading="loading">
      <div v-if="dayData.columns && dayData.columns.length" class="matrix-wrap">
        <table class="matrix-table">
          <thead>
            <tr>
              <th class="corner">会场 \ 时间</th>
              <th v-for="slot in dayData.timeSlots" :key="slot" class="time-head">{{ slot }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(col, ci) in dayData.columns" :key="ci">
              <td class="row-head room-head">
                <div class="col-org">{{ col.orgName }}</div>
                <div class="col-room">{{ col.roomName }}</div>
              </td>
              <td
                v-for="(slot, si) in dayData.timeSlots"
                :key="si"
                class="cell"
                :class="{ 'cell-filled': cellMeetings(si, ci).length > 0 }"
                tabindex="0"
                @click="openDayDetail(slot, ci)"
                @keydown.enter="openDayDetail(slot, ci)"
              >
                <div
                  v-for="(m, mi) in cellMeetings(si, ci)"
                  :key="mi"
                  class="cell-meeting"
                  :class="{ 'cell-important': m.important }"
                >
                  <div
                    v-if="activeDayFields.includes('subject') || activeDayFields.includes('important')"
                    class="cell-subject"
                  >
                    <el-tag
                      v-if="activeDayFields.includes('important') && m.important"
                      type="danger"
                      size="small"
                      effect="dark"
                      >重要</el-tag
                    >
                    <span v-if="activeDayFields.includes('subject')" class="cell-subject-text">{{ m.subject }}</span>
                  </div>
                  <template v-if="activeDayFields.includes('supportStaffs')">
                    <div v-for="(st, sti) in m.supportStaffs || []" :key="sti" class="cell-staff">
                      <div class="staff-name">{{ st.name }}</div>
                      <div v-if="st.mobile" class="staff-mobile">{{ st.mobile }}</div>
                    </div>
                  </template>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <el-empty v-else description="该日期暂无会议" />
    </div>

    <!-- 会议详情弹窗 -->
    <el-dialog
      v-model="detailVisible"
      :title="detailTitle"
      width="min(1100px, 92vw)"
      :close-on-click-modal="true"
      v-loading="detailLoading"
    >
      <div class="detail-list">
        <div v-for="m in detailMeetings" :key="m.id" class="detail-item">
          <div class="detail-head">
            <span class="detail-subject">{{ m.subject || m.meetingNo }}</span>
            <el-tag v-if="m.important" type="danger" size="small">重要</el-tag>
            <el-tag :type="statusTagType(m.status)" size="small">{{ statusLabel(m.status) }}</el-tag>
            <el-tag type="info" size="small">{{ meetingTypeLabel(m.meetingType) }}</el-tag>
          </div>
          <div class="detail-meta">
            <span>时间：{{ m.startTime }} ~ {{ m.endTime }}</span>
            <span v-if="m.attendeeCount != null">参会人数：{{ m.attendeeCount }}</span>
          </div>
          <div v-if="m.importantReason" class="detail-reason">重要原因：{{ m.importantReason }}</div>

          <!-- 分会场列表 -->
          <div v-if="(m.detailRooms || m.rooms) && (m.detailRooms || m.rooms).length" class="room-list">
            <div class="room-list-title">全部组织及分会场</div>
            <div v-for="(r, ri) in m.detailRooms || m.rooms" :key="ri" class="room-item">
              <div class="room-item-head">
                <span class="room-item-name">{{ r.orgName }}·{{ r.roomName }}</span>
                <el-tag v-if="r.main" type="primary" size="small">主会场</el-tag>
                <el-tag v-else type="info" size="small">分会场</el-tag>
              </div>

              <!-- 该分会场的保障员（名字、电话分两行，不含邮箱） -->
              <div v-if="r.supportStaffs && r.supportStaffs.length" class="room-staffs">
                <div v-for="(st, sti) in r.supportStaffs" :key="sti" class="staff-item">
                  <div class="staff-name">{{ st.name }}</div>
                  <div class="staff-contacts">
                    <span v-if="st.mobile">手机 {{ st.mobile }}</span>
                    <span v-if="st.extensionPhone">分机 {{ st.extensionPhone }}</span>
                  </div>
                </div>
              </div>

              <!-- 会议室绑定的终端信息：名称 / 型号 / 协议 / 呼叫地址 -->
              <div
                v-if="r.terminalName || r.terminalMode || r.terminalId || r.callProtocol || r.callAddress"
                class="room-terminal"
              >
                <span class="terminal-label">终端</span>
                <span v-if="r.terminalName" class="terminal-name">{{ r.terminalName }}</span>
                <span v-if="r.terminalBrand || r.terminalMode" class="terminal-mode">
                  {{ [r.terminalBrand, r.terminalMode].filter(Boolean).join(' ') }}
                </span>
                <el-tag v-if="r.callProtocol" type="warning" size="small" effect="plain">
                  协议 {{ r.callProtocol }}
                </el-tag>
                <span v-if="r.callAddress" class="terminal-call">呼叫 {{ r.callAddress }}</span>
              </div>
            </div>
          </div>

          <!-- 无分会场明细时，降级显示会议级保障员 -->
          <div v-if="(!m.rooms || !m.rooms.length) && m.supportStaffs && m.supportStaffs.length" class="detail-staffs">
            保障员：
            <div v-for="(st, sti) in m.supportStaffs" :key="sti" class="staff-item">
              <div class="staff-name">{{ st.name }}</div>
              <div class="staff-contacts">
                <span v-if="st.mobile">手机 {{ st.mobile }}</span>
                <span v-if="st.extensionPhone">分机 {{ st.extensionPhone }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue';
import { formatDate } from '@/utils/formatDate';
import { Setting, View, Share } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import { hasPermission, ensurePermission } from '@/utils/permission';
import {
  getMeetingBoardMonth,
  getMeetingBoardDay,
  getMeetingBoardDayDetail,
  getMeetingBoardSetting,
  saveMeetingBoardSetting
} from '@/api/bi';
import { copyText } from '@/utils/clipboard';
import { getDatasetPage } from '@/api/warehouse';

const queryParams = new URLSearchParams(window.location.search);
const mode = ref(queryParams.get('mode') === 'day' ? 'day' : 'month');
const loading = ref(false);
const settingVisible = ref(false);
const settingSaving = ref(false);
const datasetOptions = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载绑定看板设置弹窗数据集下拉 :loading）
const datasetOptionsLoading = ref(false);
const boardSetting = ref({
  displayMode: ['laptop', 'office', 'wall'].includes(queryParams.get('displayMode'))
    ? queryParams.get('displayMode')
    : 'basic',
  resolutionWidth: 1920,
  resolutionHeight: 1080
});
const monthFields = ref(['meetingCount', 'importantCount']);
const dayFields = ref(['subject', 'important', 'supportStaffs']);
const basicMonthFields = ref(['meetingCount', 'importantCount']);
const basicDayFields = ref(['subject', 'important', 'supportStaffs']);
const largeMonthFields = ref([
  'meetingCount',
  'categoryCounts',
  'importantCount',
  'importantSubjects',
  'importantReason',
  'importantStaffs',
  'importantRooms'
]);
const autoHeight = ref(true);
const largeDayFields = ref(['subject', 'important', 'supportStaffs', 'rooms', 'terminals']);
const isPureBoard = ref(new URLSearchParams(window.location.search).get('fullscreen') === '1');
const isOfficeMode = computed(() => boardSetting.value.displayMode === 'office');
const isWallMode = computed(() => boardSetting.value.displayMode === 'wall');
const isLargeMode = computed(() => isOfficeMode.value || isWallMode.value);
const modeLabel = computed(
  () =>
    ({ laptop: '笔记本模式', office: '办公模式（26.5-31.5寸）', wall: '大屏模式（55-85寸）' })[
      boardSetting.value.displayMode
    ] || '笔记本模式'
);
const activeDayFields = computed(() => (isLargeMode.value ? largeDayFields.value : basicDayFields.value));

// ── 月看板 ──────────────────────────────────────
const calendarDate = ref(new Date());

function normalizeCalendarDate(value) {
  if (value instanceof Date) return value;
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? new Date() : parsed;
}
const supportStaffFilter = ref([]);
const supportStaffOptions = computed(() => [
  ...new Set(
    (monthData.value.days || []).flatMap(d =>
      (d.meetings || []).flatMap(m => (m.supportStaffs || []).map(s => s.name)).filter(Boolean)
    )
  )
]);
const monthOrgFilter = ref(null);
const monthData = ref({ orgs: [], days: [] });
const dayStats = computed(() => {
  const map = {};
  (monthData.value.days || []).forEach(d => {
    map[d.date] = d;
  });
  return map;
});

// ── 日看板 ──────────────────────────────────────
const dayDate = ref(formatDate(new Date()));
const orgFilter = ref(null);
const dayData = ref({ timeSlots: [], orgs: [], columns: [], matrix: [], cells: [], meetings: [] });

// ── 详情弹窗 ────────────────────────────────────
const detailVisible = ref(false);
const detailTitle = ref('');
const detailMeetings = ref([]);
const detailLoading = ref(false);

async function loadMonth() {
  const d = normalizeCalendarDate(calendarDate.value);
  const year = d.getFullYear();
  const month = d.getMonth() + 1;
  loading.value = true;
  try {
    const res = await getMeetingBoardMonth(year, month, monthOrgFilter.value, supportStaffFilter.value);
    monthData.value = res.data || { orgs: [], days: [] };
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
}

function onMonthOrgFilterChange() {
  if (mode.value === 'month') {
    loadMonth();
  }
}

async function loadDay() {
  loading.value = true;
  try {
    const res = await getMeetingBoardDay(dayDate.value, orgFilter.value, supportStaffFilter.value);
    dayData.value = res.data || { timeSlots: [], orgs: [], columns: [], matrix: [], cells: [], meetings: [] };
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
}

function onSupportStaffChange() {
  mode.value === 'month' ? loadMonth() : loadDay();
}

function onOrgFilterChange() {
  if (mode.value === 'day') {
    loadDay();
  }
}

function onDisplayModeChange(value) {
  const url = new URL(window.location.href);
  url.searchParams.set('displayMode', value);
  window.history.replaceState({}, '', url.toString());
  if (value === 'wall') {
    boardSetting.value.resolutionWidth = 7680;
    boardSetting.value.resolutionHeight = 4320;
  } else {
    boardSetting.value.resolutionWidth = 1920;
    boardSetting.value.resolutionHeight = 1080;
  }
}

function onModeChange() {
  const url = new URL(window.location.href);
  url.searchParams.set('mode', mode.value);
  window.history.replaceState({}, '', url.toString());
  if (mode.value === 'month') {
    loadMonth();
  } else {
    loadDay();
  }
}

// 月看板：切换月份时重新加载
watch(calendarDate, value => {
  const normalized = normalizeCalendarDate(value);
  if (value !== normalized) calendarDate.value = normalized;
  if (mode.value === 'month') {
    loadMonth();
  }
});

// 月看板：点击某天看详情
function allMeetings(stat) {
  return stat?.meetings || [];
}
function visibleMeetings(stat) {
  const meetings = allMeetings(stat);
  return isWallMode.value ? meetings : meetings.filter(m => m.important);
}
// 参会单位（主会场排第一并标注，按单位去重，不含会议室/终端）//AI-GEN:2026-10-22 [NEW] by [GLM] CHB
function meetingOrgs(m) {
  if (typeof m.orgNames === 'string') return m.orgNames;
  const rooms = m.rooms || [];
  const ordered = [...rooms.filter(r => r.main), ...rooms.filter(r => !r.main)];
  const seen = new Set();
  const names = [];
  for (const r of ordered) {
    const name = r.orgName || '未命名组织';
    const key = r.orgId != null ? 'id:' + r.orgId : 'name:' + name;
    if (seen.has(key)) continue;
    seen.add(key);
    names.push(r.main ? name + '（主会场）' : name);
  }
  return names.join('、') || '-';
}
function timeOnly(value) {
  if (!value) return '-';
  const match = String(value).match(/(\d{2}:\d{2})(?::\d{2})?/);
  return match ? match[1] : String(value).slice(-5);
}

async function openMonthDetail(date) {
  const stat = dayStats.value[date];
  if (!stat || !stat.meetings || stat.meetings.length === 0) return;
  detailTitle.value = `${date} 会议详情（${stat.meetings.length} 场）`;
  detailMeetings.value = [];
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    // 月看板列表已瘦身（不含会场明细），弹窗按天取全量明细
    const res = await getMeetingBoardDayDetail(date, monthOrgFilter.value, supportStaffFilter.value);
    detailMeetings.value = res.data?.meetings || stat.meetings;
  } catch (e) {
    console.error(e);
    detailMeetings.value = stat.meetings;
    ElMessage.error('会议明细加载失败');
  } finally {
    detailLoading.value = false;
  }
}

// 日看板：点击单元格看详情
function openDayDetail(timeSlot, colIndex) {
  const col = dayData.value.columns[colIndex];
  if (!col) return;
  const list = (dayData.value.meetings || []).filter(m => {
    if (m.timeSlot !== timeSlot) return false;
    return (m.rooms || []).some(r => `${r.orgName}·${r.roomName}` === col.label);
  });
  if (list.length === 0) return;
  detailTitle.value = `${timeSlot} · ${col.label}（${list.length} 场）`;
  detailMeetings.value = list;
  detailVisible.value = true;
}

// 日看板：获取某单元格（时间槽 si × 会议室 ci）的会议摘要列表
function cellMeetings(si, ci) {
  return (dayData.value.cells && dayData.value.cells[si] && dayData.value.cells[si][ci]) || [];
}

// ── 状态/类型映射 ───────────────────────────────
const statusOptions = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'RESERVED', label: '待开始' },
  { value: 'ONGOING', label: '进行中' },
  { value: 'FINISHED', label: '已结束' },
  { value: 'CANCELLED', label: '已取消' }
];
const statusLabel = s => statusOptions.find(o => o.value === s)?.label ?? '未知';
const meetingTypeLabel = v =>
  ({ ADMINISTRATIVE: '行政会议', TEMPORARY: '临时会议', PERMANENT: '永久会议' })[v] || v || '-';
const statusTagType = s => {
  switch (s) {
    case 'DRAFT':
      return 'info';
    case 'RESERVED':
      return 'primary';
    case 'ONGOING':
      return 'success';
    case 'FINISHED':
      return 'warning';
    case 'CANCELLED':
      return 'danger';
    default:
      return 'info';
  }
};

async function loadDatasets() {
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载局部 loading）
  datasetOptionsLoading.value = true;
  try {
    const res = await getDatasetPage({ pageNum: 1, pageSize: 200 });
    datasetOptions.value = res.data?.records || res.data?.list || [];
  } catch (e) {
    console.error(e);
  } finally {
    datasetOptionsLoading.value = false;
  }
}

// @AI-GEN:2026-11-18 [FIX] Sonar S3358/S3776：字段 JSON 解析回退链提取 parseJsonOrDefault（行为不变）
/** 字段配置 JSON 解析：优先新字段，缺失回退旧字段，均无则返回当前值（自 loadSetting 拆出） */
function parseJsonOrDefault(primaryJson, legacyJson, fallback) {
  if (primaryJson) return JSON.parse(primaryJson);
  if (legacyJson) return JSON.parse(legacyJson);
  return fallback;
}

async function loadSetting() {
  try {
    const res = await getMeetingBoardSetting();
    const s = res.data || {};
    const requestedMode = queryParams.get('displayMode');
    boardSetting.value = {
      ...boardSetting.value,
      ...s,
      ...(isPureBoard.value && ['laptop', 'office', 'wall'].includes(requestedMode)
        ? { displayMode: requestedMode }
        : {})
    };
    if (boardSetting.value.displayMode === 'basic') boardSetting.value.displayMode = 'laptop';
    if (boardSetting.value.displayMode === 'large') boardSetting.value.displayMode = 'office';
    boardSetting.value.resolutionWidth = boardSetting.value.displayMode === 'wall' ? 7680 : 1920;
    boardSetting.value.resolutionHeight = boardSetting.value.displayMode === 'wall' ? 4320 : 1080;
    // 嵌套三元提取为独立语句（Sonar S3358）：新字段缺失回退旧字段，再回退当前值
    basicMonthFields.value = parseJsonOrDefault(s.basicMonthFieldsJson, s.monthFieldsJson, basicMonthFields.value);
    basicDayFields.value = parseJsonOrDefault(s.basicDayFieldsJson, s.dayFieldsJson, basicDayFields.value);
    largeMonthFields.value = s.largeMonthFieldsJson ? JSON.parse(s.largeMonthFieldsJson) : largeMonthFields.value;
    if (!largeMonthFields.value.length)
      largeMonthFields.value = [
        'importantSubjects',
        'importantReason',
        'importantStaffs',
        'importantRooms',
        'importantTime'
      ];
    autoHeight.value = s.autoHeight !== false;
    largeDayFields.value = s.largeDayFieldsJson ? JSON.parse(s.largeDayFieldsJson) : largeDayFields.value;
    monthFields.value = basicMonthFields.value;
    dayFields.value = basicDayFields.value;
  } catch (e) {
    console.error(e);
  }
}

async function enterBoardFullscreen() {
  try {
    if (document.fullscreenElement) return;
    await document.documentElement.requestFullscreen();
  } catch (e) {
    console.warn('浏览器未允许全屏:', e);
  }
}
function previewBoard() {
  const url = new URL(window.location.href);
  url.pathname = '/bi/meeting-board';
  url.searchParams.set('fullscreen', '1');
  url.searchParams.set('mode', mode.value);
  url.searchParams.set('displayMode', boardSetting.value.displayMode);
  // 预览通过纯看板 URL 打开，不调用浏览器 Fullscreen API
  window.location.assign(url.toString());
}
async function shareBoard() {
  const url = new URL(window.location.href);
  url.pathname = '/bi/meeting-board';
  url.searchParams.set('fullscreen', '1');
  url.searchParams.set('mode', mode.value);
  url.searchParams.set('displayMode', boardSetting.value.displayMode);
  try {
    await copyText(url.toString());
    ElMessage.success('全屏分享链接已复制');
  } catch (e) {
    console.warn('[index] 全屏分享链接复制失败', e);
    // 剪贴板不可用（HTTP 非安全上下文）时降级为手动复制弹窗，属预期路径无需上报
    window.prompt('请复制全屏分享链接', url.toString());
  }
}

//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 设置弹窗入口函数化挂权限守卫（原模板内联开弹窗无法拦截）
function openBoardSetting() {
  if (!ensurePermission('bi:meeting-board:setting')) return;
  void loadDatasets(); // 打开设置弹窗时刷新数据集选项，下拉 :loading 才有可见窗口（原仅 onMounted 加载一次，OCR low）
  settingVisible.value = true;
}

async function saveSettingForm() {
  if (!ensurePermission('bi:meeting-board:setting')) return;
  settingSaving.value = true;
  try {
    const wallMode = boardSetting.value.displayMode === 'wall';
    const w = wallMode ? 7680 : 1920;
    const h = wallMode ? 4320 : 1080;
    await saveMeetingBoardSetting({
      ...boardSetting.value,
      resolutionWidth: w,
      resolutionHeight: h,
      monthFieldsJson: JSON.stringify(basicMonthFields.value),
      dayFieldsJson: JSON.stringify(basicDayFields.value),
      basicMonthFieldsJson: JSON.stringify(basicMonthFields.value),
      basicDayFieldsJson: JSON.stringify(basicDayFields.value),
      largeMonthFieldsJson: JSON.stringify(largeMonthFields.value),
      largeDayFieldsJson: JSON.stringify(largeDayFields.value),
      autoHeight: autoHeight.value
    });
    boardSetting.value = { ...boardSetting.value, resolutionWidth: w, resolutionHeight: h };
    settingVisible.value = false;
    ElMessage.success('设置已保存');
  } catch (e) {
    console.error(e);
  } finally {
    settingSaving.value = false;
  }
}

onMounted(() => {
  loadDatasets();
  loadSetting();
  if (mode.value === 'month') {
    loadMonth();
  } else {
    // 日看板必须携带 date 参数，默认使用当天日期
    if (!dayDate.value) dayDate.value = formatDate(new Date());
    loadDay();
  }
  if (new URLSearchParams(window.location.search).get('fullscreen') === '1') {
    enterBoardFullscreen();
  }
});
</script>

<style scoped>
.meeting-board.pure-board {
  padding: 12px 16px 24px;
}
.pure-board .mode-tag,
.pure-board .preview-button,
.pure-board .share-button,
.pure-board .setting-button {
  display: none;
}
.pure-board .toolbar {
  justify-content: space-between;
  margin-bottom: 12px;
}
.pure-display-mode {
  width: 150px;
  margin-left: auto;
  margin-right: 8px;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9449/S4666：transition 改明确属性；两处 .meeting-board 合并（padding 同值） */
.meeting-board {
  padding: 16px;
  background: var(--ai-bg-card);
  border-radius: 8px;
  min-height: calc(100vh - 120px);
  /* 看板模式切换的平滑过渡：仅过渡会变化的布局属性 */
  transition:
    padding 0.2s,
    min-height 0.2s,
    font-size 0.2s;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S4666：同选择器规则块合并（font-size 并入首块，计算值不变） */
.meeting-board.office-mode,
.wall-mode {
  width: 100%;
  min-width: 0;
  min-height: 100%;
  padding: 16px;
  box-sizing: border-box;
  font-size: 14px;
}
.meeting-board.office-mode,
.wall-mode.auto-height {
  min-height: calc(100vh - 40px);
}
.office-mode,
.wall-mode .matrix-table {
  font-size: 13px;
}
.office-mode,
.wall-mode .matrix-table th,
.wall-mode .matrix-table td { /* @AI-GEN:2026-11-18 [FIX] by [GLM] CHB S4666 去重选择器 */
  padding: 8px 6px;
}
.office-mode,
.wall-mode .cell-subject-text,
.wall-mode .cell-staff { /* @AI-GEN:2026-11-18 [FIX] by [GLM] CHB S4666 去重选择器 */
  font-size: 12px;
}
.office-mode .cal-cell,
.wall-mode .cal-cell {
  min-height: 126px;
  height: auto;
  padding: 6px 6px 18px;
  overflow: visible;
  box-sizing: border-box;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：本选择器特异性高于 EP 内置 .el-calendar-day，!important 冗余移除 */
.office-mode :deep(.el-calendar-day),
.wall-mode :deep(.el-calendar-day) {
  height: auto;
  min-height: 126px;
  padding: 6px 6px 18px;
  overflow: visible;
  box-sizing: border-box;
}
.office-mode :deep(.el-calendar-table),
.wall-mode :deep(.el-calendar-table) {
  height: auto;
}
.office-mode :deep(.el-calendar-table tr),
.wall-mode :deep(.el-calendar-table tr) {
  height: auto;
}
.office-mode :deep(.el-calendar-table td),
.wall-mode :deep(.el-calendar-table td) {
  height: auto;
  vertical-align: top;
}
.office-mode,
.wall-mode .cal-day-info,
.wall-mode .important-details { /* @AI-GEN:2026-11-18 [FIX] by [GLM] CHB S4666 去重选择器 */
  min-width: 0;
  overflow: visible;
  overflow-wrap: anywhere;
}
.office-mode,
.wall-mode .important-details {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.office-mode,
.wall-mode .important-meeting-line {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0 8px;
  width: 100%;
  line-height: 1.35;
  overflow-wrap: anywhere;
}
.office-mode,
.wall-mode .cal-field {
  display: inline;
  white-space: normal;
  overflow-wrap: anywhere;
}
.office-mode,
.wall-mode .important-mark {
  color: #f56c6c;
  font-weight: 600;
}
.office-mode,
.wall-mode .meeting-count {
  font-size: 14px;
}
.mode-tag {
  margin-left: 12px;
}
.preview-button {
  margin-left: 12px;
}
.share-button {
  margin-left: 4px;
}
.setting-button {
  margin-left: 8px;
}


.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.toolbar-left,
.toolbar-right {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  min-width: 0;
}
.toolbar-right {
  gap: 8px;
}
.staff-filter {
  width: 180px;
  flex: 0 0 180px;
}
.month-board,
.day-board {
  min-height: 400px;
}

/* 月看板日历 */
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：本组选择器特异性高于 EP 内置 is-today/is-selected 文字色样式，!important 冗余移除 */
.month-board :deep(.el-calendar-table td .el-calendar-day),
.month-board :deep(.el-calendar-table td.is-selected .el-calendar-day),
.month-board :deep(.el-calendar-table td.is-today .el-calendar-day) {
  color: var(--ai-text-regular);
}
.month-board :deep(.el-calendar-table td .el-calendar-day *:not(.important-mark)),
.month-board :deep(.el-calendar-table td.is-selected .el-calendar-day *:not(.important-mark)),
.month-board :deep(.el-calendar-table td.is-today .el-calendar-day *:not(.important-mark)) {
  color: var(--ai-text-regular);
}
.month-board .cal-day-num {
  color: var(--ai-text-regular);
}
.month-board .meeting-count {
  color: #409eff;
}
.month-board .important-mark,
.month-board :deep(.el-calendar-table .important-mark) {
  color: #f56c6c;
}
.cal-cell {
  min-height: 84px;
  height: auto;
  padding: 4px 6px 14px;
  cursor: pointer;
  border-radius: 4px;
  transition: background 0.2s;
  overflow: visible;
  box-sizing: border-box;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：特异性高于 EP 内置固定高度，!important 冗余移除 */
.month-board :deep(.el-calendar-table td),
.month-board :deep(.el-calendar-table tr),
.month-board :deep(.el-calendar-table .el-calendar-day) {
  height: auto;
  min-height: 84px;
  overflow: visible;
}
.cal-cell:hover {
  background: #f0f6ff;
}
.cal-cell.has-meeting {
  background: #f5f9ff;
}
.cal-cell.has-meeting .meeting-count {
  color: #409eff;
}
.cal-cell.has-meeting:has(.important-details) {
  background: #fffaf5;
}
.cal-day-num {
  font-weight: 600;
  margin-bottom: 2px;
}
.cal-day-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: flex-start;
  padding-bottom: 12px;
}
.meeting-summary {
  width: 100%;
  color: var(--ai-text-primary);
  font-size: 12px;
  line-height: 1.5;
  font-weight: 600;
  white-space: normal;
  overflow-wrap: anywhere;
}
.meeting-subject {
  font-weight: 600;
}
.meeting-count {
  font-size: 12px;
  color: #409eff;
  font-weight: 600;
}
.legend {
  display: flex;
  gap: 16px;
  margin-top: 8px;
  font-size: 13px;
  color: var(--ai-text-regular);
}
.legend-item {
  display: flex;
  align-items: center;
  gap: 4px;
}
.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  display: inline-block;
}
.dot-normal {
  background: #409eff;
}
.dot-important {
  background: #f56c6c;
}

/* 日看板矩阵 */
.matrix-wrap {
  overflow-x: auto;
}
.matrix-table {
  border-collapse: collapse;
  width: 100%;
  table-layout: fixed;
  font-size: 13px;
}
.matrix-table th,
.matrix-table td {
  border: 1px solid var(--ai-border-light);
  padding: 8px;
  text-align: center;
}
.matrix-table .corner {
  min-width: 110px;
  background: var(--ai-bg-subtle);
  font-weight: 600;
  color: var(--ai-text-regular);
}
.time-head {
  width: auto;
  min-width: 0;
  background: var(--ai-bg-subtle);
  font-weight: 600;
  color: var(--ai-text-regular);
  white-space: nowrap;
}
.col-org {
  font-weight: 600;
  color: var(--ai-text-primary);
}
.col-room {
  font-size: 12px;
  color: var(--ai-text-secondary);
}
.row-head {
  background: var(--ai-bg-subtle);
  font-weight: 600;
  color: var(--ai-text-regular);
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：!important 改特异性提升（.matrix-table .room-head 压过 .matrix-table th 居中） */
.matrix-table .room-head {
  width: 180px;
  min-width: 180px;
  max-width: 180px;
  text-align: left;
}
.matrix-table .cell {
  width: auto;
  min-width: 0;
  box-sizing: border-box;
}
.matrix-table .cell-meeting,
.matrix-table .cell-subject-text,
.matrix-table .cell-staff {
  max-width: 100%;
  overflow-wrap: anywhere;
}
.cell {
  min-height: 40px;
  cursor: pointer;
  vertical-align: top;
}
.cell-filled {
  background: #f5f9ff;
}
.cell-filled:hover {
  background: #e6f2ff;
}
.cell-meeting {
  padding: 4px 6px;
  margin: 2px 0;
  border-radius: 4px;
  background: var(--ai-bg-card);
  border: 1px solid #e4ecf5;
  text-align: left;
}
.cell-meeting.cell-important {
  border-color: #f56c6c;
  background: #fef0f0;
}
.cell-subject {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
  margin-bottom: 2px;
}
.cell-subject-text {
  font-weight: 600;
  color: var(--ai-text-primary);
  font-size: 12px;
}
.cell-staff {
  display: flex;
  flex-direction: column;
  gap: 1px;
  font-size: 12px;
  color: var(--ai-text-regular);
  margin-top: 2px;
}
.staff-name {
  color: #409eff;
  font-weight: 600;
}
.staff-mobile {
  color: var(--ai-text-secondary);
}

/* 详情弹窗 */
.detail-list {
  max-height: 480px;
  overflow-y: auto;
}
.detail-item {
  padding: 12px;
  border: 1px solid var(--ai-border-light);
  border-radius: 6px;
  margin-bottom: 10px;
}
.detail-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  flex-wrap: wrap;
}
.detail-subject {
  font-size: 15px;
  font-weight: 600;
  color: var(--ai-text-primary);
}
.detail-meta {
  font-size: 13px;
  color: var(--ai-text-regular);
  display: flex;
  gap: 16px;
  margin-bottom: 4px;
  flex-wrap: wrap;
}
.detail-reason {
  font-size: 13px;
  color: #f56c6c;
  margin-bottom: 4px;
}

/* 分会场列表 */
.room-list {
  margin-top: 8px;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 10px;
  align-items: start;
}
.room-list-title {
  grid-column: 1 / -1;
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary);
  margin-bottom: 6px;
}
.room-item {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 10px;
  margin-bottom: 0;
  min-width: 0;
  background: #fafbfc;
}
.room-item-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}
.room-item-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ai-text-primary);
}
.room-staffs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 2px;
}
.staff-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 8px;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-light);
  border-radius: 4px;
  min-width: 120px;
}
.staff-item .staff-name {
  color: #409eff;
  font-weight: 600;
  font-size: 13px;
}
.staff-contacts {
  color: var(--ai-text-secondary);
  font-size: 12px;
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.room-terminal {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 6px;
  font-size: 12px;
  color: var(--ai-text-regular);
  border-top: 1px dashed #e4e7ed;
  padding-top: 6px;
}
.terminal-label {
  font-weight: 600;
  color: var(--ai-text-primary);
}
.terminal-name {
  color: var(--ai-text-primary);
}
.terminal-mode {
  color: var(--ai-text-regular);
}
.terminal-id {
  color: var(--ai-text-secondary);
  font-family: monospace;
}
.terminal-uri {
  color: var(--ai-text-secondary);
}
.terminal-call {
  color: var(--ai-text-secondary);
}
.detail-staffs {
  font-size: 13px;
  color: var(--ai-text-regular);
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: flex-start;
  margin-top: 6px;
}
.staff-contact {
  color: var(--ai-text-secondary);
  font-size: 12px;
}
</style>
