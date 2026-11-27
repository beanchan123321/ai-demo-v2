<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：ImgWithoutAlt 装饰图 alt="" + aria-hidden-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 按钮组件默认底色蓝色改绿色，对齐全站主色-->
<!--AI-GEN:2026-10-21 [MOD] by [GLM] CHB-->
<!--AI-GEN:2026-10-12 [NEW] by [GLM] ZR-->
<template>
  <!-- 文字组件：支持字号/颜色/加粗/斜体/下划线/对齐/竖排/行高/超链接 -->
  <div v-if="comp.type === 'text'" class="cb-text" :style="textStyle">
    <a
      v-if="comp.props.linkEnabled && comp.props.linkUrl"
      :href="comp.props.linkUrl"
      :target="comp.props.linkTarget || '_blank'"
      style="color: inherit; text-decoration: underline"
    >
      {{ comp.props.content || '文字内容' }}
    </a>
    <template v-else>{{ comp.props.content || '文字内容' }}</template>
  </div>

  <!-- 图片组件：来源(URL/上传) + 填充模式 + 对齐 + 圆角 + 透明度 -->
  <!-- @AI-GEN:2026-11-18 [FIX] Sonar ImgWithoutAlt：画布图片组件为用户自选装饰图，alt 置空并 aria-hidden -->
  <img
    v-else-if="comp.type === 'image' && comp.props.src"
    :src="comp.props.src"
    alt=""
    aria-hidden="true"
    :style="{
      width: '100%',
      height: '100%',
      objectFit: comp.props.fit || 'cover',
      borderRadius: (comp.props.radius || 0) + 'px',
      opacity: (comp.props.opacity ?? 100) / 100,
      display: 'block',
      margin: comp.props.align === 'left' ? '0 auto 0 0' : comp.props.align === 'right' ? '0 0 0 auto' : '0 auto'
    }"
  />
  <div v-else-if="comp.type === 'image'" class="cb-placeholder">
    <el-icon :size="28" color="#909399"><Picture /></el-icon>
    <span>在右侧配置图片</span>
  </div>

  <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（透传面板过滤条件：过滤组件「应用」对自定义组件生效）-->
  <TerminalOverviewBlock
    v-else-if="comp.type === 'terminal-overview'"
    :comp="comp"
    :panel-id="panelId"
    :panel-filters="comp._panelFilters || []"
  />

  <McuOverviewBlock
    v-else-if="comp.type === 'mcu-overview'"
    :comp="comp"
    :panel-id="panelId"
    :panel-filters="comp._panelFilters || []"
  />

  <MeetingOverviewBlock
    v-else-if="comp.type === 'meeting-overview'"
    :comp="comp"
    :panel-id="panelId"
    :panel-filters="comp._panelFilters || []"
  />

  <MeetingRoomOverviewBlock
    v-else-if="comp.type === 'room-overview'"
    :comp="comp"
    :panel-id="panelId"
    :panel-filters="comp._panelFilters || []"
  />

  <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（媒体类：视频组件，url/flv 双模式）-->
  <div
    v-else-if="comp.type === 'video'"
    class="cb-video"
    :style="{
      width: '100%',
      height: '100%',
      background: comp.props.poster ? `url(${comp.props.poster}) center/cover` : '#000'
    }"
  >
    <video
      v-if="comp.props.url"
      :src="comp.props.url"
      :autoplay="false"
      :muted="comp.props.muted !== false"
      :loop="!!comp.props.loop"
      :controls="comp.props.controls !== false"
      :poster="comp.props.poster || undefined"
      style="width: 100%; height: 100%; object-fit: contain"
    />
    <div v-else class="cb-placeholder">
      <el-icon :size="28" color="#909399"><VideoPlay /></el-icon><span>在右侧配置视频地址</span>
    </div>
  </div>

  <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（媒体类：边框装饰，SVG 预设库）-->
  <div
    v-else-if="comp.type === 'decoration'"
    class="cb-decoration"
    :style="{ opacity: (comp.props.opacity ?? 100) / 100, color: comp.props.color || '#2e7cf6' }"
  >
    <DecorationPreset :preset="comp.props.preset || 'tech-1'" />
  </div>

  <!-- @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器：页签头由本组件渲染，子图表由画布层按归属绝对定位覆盖其上 -->
  <TabContainer
    v-else-if="comp.type === 'tab'"
    :comp="comp"
    :active-key="tabActiveKey || comp.props?.defaultTab || (comp.props?.tabs || [])[0]?.key || ''"
    :editable="true"
    @change="key => emit('tab-change', key)"
  />

  <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（表单类：下拉查询/日期范围/数据钻取）-->
  <FilterFormBlocks
    v-else-if="comp.type === 'filter-select' || comp.type === 'filter-daterange' || comp.type === 'filter-drill'"
    :comp="comp"
    :panel-id="panelId"
    :model-value="comp._filterValue"
    :target-chart="targetChart"
    @update:model-value="v => emit('filter-value', { comp, value: v })"
    @filter-change="e => emit('filter-change', e)"
    @drill-trigger="e => emit('drill-trigger', e)"
  />

  <!-- 按钮组件：显示文本 + 样式 + 点击事件(打开链接) -->
  <div v-else-if="comp.type === 'button'" class="cb-button-wrap">
    <a
      v-if="comp.props.event === 'link' && comp.props.linkUrl"
      :href="comp.props.linkUrl"
      :target="comp.props.linkTarget || '_blank'"
      class="cb-button"
      :style="buttonStyle"
      @click.stop
      >{{ comp.props.text || '按钮' }}</a
    >
    <button v-else class="cb-button" :style="buttonStyle" @click.stop>{{ comp.props.text || '按钮' }}</button>
  </div>
</template>

<script setup>
/**
 * 画布组件渲染块 —— 文字/图片/按钮三种静态组件的统一渲染器，
 * 供编辑器画布、预览弹窗、发布查看页、快照渲染器复用。
 */
import { computed } from 'vue';
import TerminalOverviewBlock from './TerminalOverviewBlock.vue';
import McuOverviewBlock from './McuOverviewBlock.vue';
import MeetingOverviewBlock from './MeetingOverviewBlock.vue';
import MeetingRoomOverviewBlock from './MeetingRoomOverviewBlock.vue';
//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（表单类过滤组件 + 装饰预设）
import FilterFormBlocks from './FilterFormBlocks.vue';
import DecorationPreset from './DecorationPreset.vue';
import TabContainer from './TabContainer.vue'; //@AI-GEN:2026-11-12 [NEW] by [GLM] ZR（Tab 容器组件壳）

//@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（加 targetChart 与表单过滤 emits）
const props = defineProps({
  /** 组件对象 { type, name, props: {...} } */
  comp: { type: Object, required: true },
  panelId: { type: [String, Number], default: null },
  targetChart: { type: Object, default: null },
  /** Tab 容器：当前激活页签 key（受控；由宿主维护 map 并回写） */
  tabActiveKey: { type: String, default: '' }
});
const emit = defineEmits(['filter-value', 'filter-change', 'drill-trigger', 'tab-change']);

const textStyle = computed(() => {
  const p = props.comp.props || {};
  return {
    width: '100%',
    height: '100%',
    display: 'flex',
    flexDirection: 'column',
    justifyContent: 'center',
    overflow: 'hidden',
    fontSize: (p.fontSize || 24) + 'px',
    color: p.color || '#ffffff',
    fontWeight: p.bold ? 'bold' : 'normal',
    fontStyle: p.italic ? 'italic' : 'normal',
    textDecoration: p.underline ? 'underline' : 'none',
    textAlign: p.align || 'center',
    writingMode: p.vertical ? 'vertical-rl' : 'horizontal-tb',
    lineHeight: p.lineHeight || 1.5,
    padding: '8px',
    boxSizing: 'border-box',
    wordBreak: 'break-all',
    whiteSpace: 'pre-wrap'
  };
});

const buttonStyle = computed(() => {
  const p = props.comp.props || {};
  return {
    background: p.bgColor || '#16a34a',
    color: p.color || '#ffffff',
    fontSize: (p.fontSize || 16) + 'px',
    borderRadius: (p.radius || 6) + 'px',
    border: 'none',
    padding: '10px 24px',
    cursor: 'pointer',
    display: 'inline-block',
    textDecoration: 'none',
    textAlign: 'center'
  };
});
</script>

<style scoped>
.cb-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 100%;
  color: #909399;
  font-size: 12px;
}
.cb-button-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  overflow: hidden;
}
</style>
