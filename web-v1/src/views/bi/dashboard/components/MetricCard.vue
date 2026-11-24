<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 指标卡默认底色由蓝色调改绿色调，对齐全站主色-->
<!--AI-GEN:2026-10-23 [NEW] by [Kimi] CHB（指标卡 DOM 渲染组件：还原设计图布局——标题+?说明左上、数值+单位左下、装饰图右侧，供编辑器画布/预览/发布查看页/大屏快照渲染器复用）-->
<template>
  <div ref="rootElement" class="metric-card" :style="cardStyle">
    <div class="mc-header">
      <span class="mc-title" :style="{ color: titleColor, fontSize: titleFontSize + 'px' }">{{ title }}</span>
      <el-tooltip v-if="tip" :content="tip" placement="top" effect="dark" :show-after="100">
        <span class="mc-tip-icon" :style="{ color: subColor, borderColor: subColor }">?</span>
      </el-tooltip>
    </div>
    <div class="mc-footer">
      <div class="mc-value-line">
        <span class="mc-value" :style="{ fontSize: valueFontSize + 'px', color: valueColor }">{{ displayValue }}</span>
        <span v-if="unit" class="mc-unit" :style="{ fontSize: unitFontSize + 'px', color: subColor }">{{ unit }}</span>
      </div>
      <div v-if="labelDim" class="mc-dim" :style="{ color: subColor }">按 {{ labelDim }} 统计</div>
    </div>
    <img v-if="bgImage" class="mc-deco" :src="bgImage" alt="" />
    <div v-if="!hasData" class="mc-empty">暂无数据</div>
  </div>
</template>

<script setup>
/**
 * 指标卡渲染组件（chart.type === 'label'）。
 *
 * 不再走 ECharts graphic，改为 DOM 渲染以还原设计图：
 * - 标题固定左上角，右侧可带 ? 说明图标（customAttr.tip，悬停显示）
 * - 数值 + 统计单位（customAttr.unit）固定左下角，字号随卡片高度自适应
 * - 背景颜色（customAttr.bgColor，默认浅蓝；暗色主题默认半透明蓝）
 * - 背景图片（customAttr.bgImage）作为右侧装饰图，不再是整卡背景
 *
 * 取数口径与原 ECharts 实现一致：优先取 Y 轴度量字段第一条非空行，
 * 未配置时回退第一行第一列；维度说明取 X 轴字段中文名。
 */
import { ref, computed, onMounted, onBeforeUnmount } from 'vue';

const props = defineProps({
  /** 图表对象：需含 title/name/xAxis/yAxis/customAttr/_data */
  chart: { type: Object, required: true },
  /** 看板主题：'dark' | 'light' */
  theme: { type: String, default: 'light' }
});

// 维度显示名兜底：数据集字段显示名是英文原名时映射为中文（与原 ECharts 实现一致）
const FIELD_CN = {
  meeting_status_name: '会议状态',
  meeting_type_name: '会议类型',
  meeting_subject: '会议主题',
  attendee_count: '参会人数',
  room_location: '会议室位置',
  room_name: '会议室名称',
  room_ref_id: '会议室关联ID',
  device_status_name: '设备状态',
  fault_count: '故障数',
  ongoing_meeting_count: '进行中会议数',
  has_online_meeting: '是否有进行中会议',
  terminal_count: '绑定终端数',
  inspection_fault_unresolved_total: '未处理故障数'
};

const attrs = computed(() => {
  try {
    return props.chart.customAttr ? JSON.parse(props.chart.customAttr) : {};
  } catch {
    return {};
  }
});

const title = computed(() => props.chart.title || props.chart.name || '指标卡');
const tip = computed(() => attrs.value.tip || '');
const unit = computed(() => attrs.value.unit || '');
const bgImage = computed(() => attrs.value.bgImage || '');

const isDark = computed(() => props.theme === 'dark');
const valueColor = computed(() => (isDark.value ? '#e0e0e0' : '#30343b'));
const titleColor = computed(() => (isDark.value ? '#d7dee8' : '#3a4149'));
const subColor = computed(() => (isDark.value ? '#9aa7b8' : '#8b97a6'));
const cardStyle = computed(() => ({
  background: attrs.value.bgColor || (isDark.value ? 'rgba(22,163,74,0.12)' : '#eaf7ee')
}));

// 轴配置是双重 JSON 编码（选项值本身是 JSON 字符串）
const decodeAxisFirst = axisJson => {
  try {
    const first = JSON.parse(axisJson || '[]')[0];
    if (!first) return null;
    if (typeof first === 'string') {
      try {
        return JSON.parse(first);
      } catch {
        return null;
      }
    }
    if (typeof first === 'object') return first;
  } catch {
    /* 忽略解析失败 */
  }
  return null;
};

const metricData = computed(() => {
  const fields = props.chart._data?.fields || [];
  const rows = props.chart._data?.rows || [];
  const yObj = decodeAxisFirst(props.chart.yAxis);
  const xObj = decodeAxisFirst(props.chart.xAxis);
  const measure = yObj?.originName || null;
  let dim = '';
  if (xObj) {
    // 优先取查询结果里数据集字段的中文名（label），旧图表里存的 name 可能是改名前的英文
    const cur = fields.find(f => f.name === xObj.originName);
    dim = (cur && cur.label) || xObj.name || xObj.originName || '';
  }
  if (dim && !/[一-龥]/.test(dim) && FIELD_CN[dim]) dim = FIELD_CN[dim];
  let val = null;
  if (rows.length) {
    const row = (measure ? rows.find(r => r[measure] != null && r[measure] !== '') : null) || rows[0];
    val = measure && row[measure] != null && row[measure] !== '' ? row[measure] : Object.values(row)[0];
  }
  return { val, dim };
});

const hasData = computed(() => metricData.value.val != null && metricData.value.val !== '');
const displayValue = computed(() => (hasData.value ? String(metricData.value.val) : '--'));
const labelDim = computed(() => metricData.value.dim);

// 字号随卡片高度自适应（大屏 fit 模式下整体 transform scale，无需额外处理）
const rootElement = ref(null);
const cardHeight = ref(140);
let resizeObserver = null;

const valueFontSize = computed(() => Math.min(72, Math.max(20, Math.round(cardHeight.value * 0.28))));
const unitFontSize = computed(() => Math.min(32, Math.max(12, Math.round(valueFontSize.value * 0.5))));
const titleFontSize = computed(() => Math.min(20, Math.max(12, Math.round(cardHeight.value * 0.11))));

onMounted(() => {
  const measure = () => {
    cardHeight.value = rootElement.value?.clientHeight || 140;
  };
  measure();
  // 布局稳定后再量一次（预览弹窗/画布缩放 settle 后 clientHeight 才准确）
  requestAnimationFrame(measure);
  setTimeout(measure, 300);
  if (rootElement.value) {
    resizeObserver = new ResizeObserver(measure);
    resizeObserver.observe(rootElement.value);
  }
});

onBeforeUnmount(() => resizeObserver?.disconnect());
</script>

<style scoped>
.metric-card {
  position: relative;
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  border-radius: 8px;
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.mc-header {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.mc-title {
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mc-tip-icon {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 15px;
  height: 15px;
  border: 1px solid;
  border-radius: 50%;
  font-size: 11px;
  line-height: 1;
  cursor: help;
  user-select: none;
}
.mc-footer {
  margin-top: auto;
  position: relative;
  z-index: 1;
  max-width: 60%;
}
.mc-value-line {
  display: flex;
  flex-flow: row nowrap;
  align-items: baseline;
  gap: 4px;
  overflow: hidden;
  white-space: nowrap;
}
.mc-value {
  font-weight: 700;
  line-height: 1.1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mc-unit {
  flex: none;
  white-space: nowrap;
  overflow: hidden;
}
.mc-dim {
  margin-top: 4px;
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mc-deco {
  position: absolute;
  right: 6px;
  bottom: 6px;
  max-width: 42%;
  max-height: 78%;
  object-fit: contain;
  pointer-events: none;
}
.mc-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
  font-size: 13px;
}
</style>
