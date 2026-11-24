<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S9423 EP 内联尺寸覆盖豁免注明-->
<template>
  <!-- @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）BI 列表组件统一渲染器：
       列样式（customAttr.tableColumns）+ 行轮播（customAttr.carousel），编辑器画布/预览、嵌入渲染器、
       发布/公开链接查看页四处共用，替代各自为政的裸 el-table -->
  <div ref="rootRef" class="table-chart-root" @mouseenter="onHover(true)" @mouseleave="onHover(false)">
    <el-table
      :data="displayRows"
      class="table-chart-el"
      style="width: 100%"
      size="small"
      :height="tableHeightStyle"
      border
      stripe
      :cell-style="cellStyle"
      :header-cell-style="headerCellStyle"
    >
      <template v-if="normalizedColumns.length">
        <el-table-column
          v-for="col in normalizedColumns"
          :key="col.name"
          :prop="col.name"
          :label="col.label || col.name"
          :width="col.width || undefined"
          :min-width="col.width ? undefined : 120"
          :align="col.align || 'left'"
        />
      </template>
      <template v-else>
        <el-table-column
          v-for="field in fields"
          :key="field.name"
          :prop="field.name"
          :label="field.label || field.name"
          min-width="120"
        />
      </template>
    </el-table>
  </div>
</template>

<script setup>
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue';

const props = defineProps({
  /** 查询结果字段元数据 [{name,label}]，无列配置时的回退列 */
  fields: { type: Array, default: () => [] },
  /** 查询结果行 */
  rows: { type: Array, default: () => [] },
  /** 列配置 [{name,label,width,align,color,headerBg,headerColor}]，空/缺项回退默认列 */
  columnsConfig: { type: Array, default: null },
  /** 轮播配置 {enabled,intervalMs=3000,pauseOnHover=true,pageSize=10}，按页轮播 */
  carousel: { type: Object, default: null },
  /** 配色方案色带（customAttr.colorTheme），列表默认用第 1 色渲染表头，列级 headerBg/headerColor 优先 */
  palette: { type: Array, default: () => [] },
  /** 表格高度：缺省 100% 填满容器 */
  height: { type: [Number, String], default: null }
});

const rootRef = ref(null);

// @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 轮播不生效根治：el-table 的 height="100%" 不会把表体约束为固定高度
// （实测表格根节点 524px、内部表体 674px，表体无滚动，轮播的 scrollHeight>clientHeight 判断永远不成立）。
// 改为按容器实际像素高度传给表格，表体才会出现内部滚动条，轮播才能接管滚动；容器尺寸变化（拖拽缩放/Tab 切换）由 RO 跟随。
const tablePixelHeight = ref(null);
let resizeObserver = null;
const tableHeightStyle = computed(() =>
  props.height || (tablePixelHeight.value ? `${tablePixelHeight.value}px` : '100%')
);

onMounted(() => {
  const el = rootRef.value;
  if (!el) return;
  const sync = () => {
    const h = Math.floor(el.clientHeight || 0);
    if (h > 0 && h !== tablePixelHeight.value) tablePixelHeight.value = h;
  };
  sync();
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(sync);
    resizeObserver.observe(el);
  }
});

const normalizedColumns = computed(() =>
  (Array.isArray(props.columnsConfig) ? props.columnsConfig : []).filter(c => c && c.name)
);

const colByIndex = columnIndex => normalizedColumns.value[columnIndex] || null;

// 单元格文字颜色（列配置 color）
const cellStyle = ({ columnIndex }) => {
  const col = colByIndex(columnIndex);
  return col && col.color ? { color: col.color } : {};
};

// 表头单元格背景/文字颜色：列级配置优先，未配置时使用配色方案主色，并按底色明暗自动选黑/白文字
const isLightColor = hex => {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || '').trim());
  if (!m) return false;
  const r = Number.parseInt(m[1].slice(0, 2), 16);
  const g = Number.parseInt(m[1].slice(2, 4), 16);
  const b = Number.parseInt(m[1].slice(4, 6), 16);
  return (0.299 * r + 0.587 * g + 0.114 * b) / 255 > 0.65;
};
const headerCellStyle = ({ columnIndex }) => {
  const col = colByIndex(columnIndex);
  // 取色带上第一个足够深的颜色作表头底色（石墨等浅色主题的首色接近白色，直接使用会看起来"没生效"）
  const themeBg =
    Array.isArray(props.palette) && props.palette.length
      ? props.palette.find(c => !isLightColor(c)) || props.palette[props.palette.length - 1]
      : null;
  const style = {};
  const bg = (col && col.headerBg) || themeBg;
  if (bg) style.background = bg;
  // S3358：嵌套三元改 if 语句 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB
  let headerFg = null;
  if (bg) {
    headerFg = isLightColor(bg) ? '#303133' : '#ffffff';
  }
  const color = (col && col.headerColor) || headerFg;
  if (color) style.color = color;
  return style;
};

// ── 行轮播（按页）：每页显示 pageSize 行（默认 10），按 intervalMs 切换下一页；hover 暂停；卸载清理 ──
// @AI-GEN:2026-11-18 [MOD] by [GLM] ZR 原实现为"行数溢出时自动滚动"，行数刚好放得下时完全不轮播；
// 改为分页轮播：默认每页 10 行，数据一页放不下就按间隔翻页，行为可配置、可预期。
let timer = null;
let paused = false;

const carouselEnabled = computed(() => !!(props.carousel && props.carousel.enabled));
const intervalMs = computed(() => Number(props.carousel?.intervalMs) || 3000);
const pauseOnHover = computed(() => (props.carousel ? props.carousel.pauseOnHover !== false : true));
const pageSize = computed(() => {
  const n = Math.floor(Number(props.carousel?.pageSize) || 10);
  return Math.max(1, Math.min(200, n));
});
const pageIndex = ref(0);
const pageCount = computed(() => Math.max(1, Math.ceil((props.rows?.length || 0) / pageSize.value)));
const displayRows = computed(() => {
  if (!carouselEnabled.value || pageCount.value <= 1) return props.rows;
  const start = pageIndex.value * pageSize.value;
  return props.rows.slice(start, start + pageSize.value);
});

const onHover = enter => {
  if (!pauseOnHover.value) return;
  paused = enter;
};

const stopCarousel = () => {
  if (timer) clearInterval(timer);
  timer = null;
};

const startCarousel = () => {
  stopCarousel();
  if (!carouselEnabled.value || pageCount.value <= 1) return;
  timer = setInterval(() => {
    if (paused) return;
    pageIndex.value = (pageIndex.value + 1) % pageCount.value;
  }, intervalMs.value);
};

watch([carouselEnabled, pageCount, intervalMs], startCarousel, { immediate: true });
// 数据刷新或每页行数变化时回到第一页并重启计时，避免停留在越界页码
watch([() => props.rows, pageSize], () => {
  pageIndex.value = 0;
  startCarousel();
});
watch(pageCount, n => {
  if (pageIndex.value >= n) pageIndex.value = 0;
});

onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  resizeObserver = null;
  stopCarousel();
});
</script>

<style scoped>
/* @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）填满外层 .table-container；轮播滚动接管 el-table 内部滚动 */
.table-chart-root {
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423 豁免说明：EP el-table 以内联样式写入尺寸，必须 !important 才能强制表格铺满容器 */
.table-chart-el {
  width: 100% !important; /* NOSONAR S9423 EP 组件以内联样式写入该属性，类选择器仅 !important 可覆盖（见上方豁免说明） */
  /* 高度由组件按容器实测像素通过 height prop 下发；此处不能再用 !important 强制 100%，
     否则会覆盖内联高度，表体不产生内部滚动，轮播永远不触发 */
}
.table-chart-el :deep(.el-table__inner-wrapper) {
  height: 100%;
}
</style>
