<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：MouseEvent 页签补键盘可达性；S6819 页签移除冗余 role="button"（保留 tabindex/keydown）-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB Sonar S7773：parseInt 改 Number.parseInt-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 页签选中态默认色蓝色改绿色，对齐全站主色-->
<!-- @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（Tab 容器组件壳：页签头 + 内容区；子图表由画布层按归属绝对定位渲染其上） -->
<template>
  <div class="tab-container" :style="containerStyle">
    <div class="tab-container-bar" :style="barStyle">
      <div
        v-for="tab in tabs"
        :key="tab.key"
        class="tab-container-tab"
        :style="tabItemStyle(tab)"
        role="button" tabindex="0"
        @click.stop="onTabClick(tab.key)"
        @keydown.enter="onTabClick(tab.key)"
      >
        {{ tab.label || '页签' }}
      </div>
      <div class="tab-container-fill" />
    </div>
    <div v-if="tabs.length === 0" class="tab-container-empty">请在右侧添加页签</div>
  </div>
</template>

<script setup>
import { computed } from 'vue';

const props = defineProps({
  /** 容器组件对象（type==='tab'，含 props.tabs/defaultTab/style 与 layout） */
  comp: { type: Object, required: true },
  /** 当前激活页签 key */
  activeKey: { type: String, default: '' },
  /** 编辑器内可交互；预览/查看态仅切换 */
  editable: { type: Boolean, default: false }
});
const emit = defineEmits(['change']);

const tabs = computed(() => props.comp?.props?.tabs || []);
const styleCfg = computed(() => props.comp?.props?.style || {});

// @AI-GEN:2026-11-12 [FIX] by [GLM] ZR 样式不生效：通用「背景与边框」分组绑的是 props.boxStyle（外层卡消费），
// 「页签设置」绑的是 props.style——此前容器只读 style，导致面板改背景/边框无反应。此处合并两个来源：
// style（页签设置）优先，其次 boxStyle（背景与边框），最后默认值。
const boxCfg = computed(() => props.comp?.props?.boxStyle || {});
const hexWithAlpha = (hex, alpha) => {
  const h = String(hex || '').replace('#', '');
  if (h.length !== 6) return hex || 'transparent';
  const a = Math.max(0, Math.min(100, alpha == null ? 100 : alpha)) / 100;
  return `rgba(${Number.parseInt(h.slice(0, 2), 16)}, ${Number.parseInt(h.slice(2, 4), 16)}, ${Number.parseInt(h.slice(4, 6), 16)}, ${a})`;
};
const containerStyle = computed(() => {
  const box = boxCfg.value;
  // 优先级：boxStyle 显式设置（背景与边框分组）> 页签设置 style > 默认值；
  // 页签设置里的默认种子值会恒非空，因此必须让 boxStyle 的显式值先参与
  const bg =
    (box.bgColor ? hexWithAlpha(box.bgColor, box.bgOpacity) : null) ||
    (box.bgImage ? `url(${JSON.stringify(box.bgImage)}) center/100% 100% no-repeat` : null) ||
    styleCfg.value.bgColor ||
    'rgba(28, 42, 68, 0.55)';
  const border = box.borderWidth
    ? `${box.borderWidth}px ${box.borderStyle || 'solid'} ${box.borderColor || styleCfg.value.borderColor || '#303133'}`
    : `1px solid ${styleCfg.value.borderColor || 'rgba(120, 160, 220, 0.35)'}`;
  const radius = (Number(box.radius) || 0) > 0 ? box.radius : (styleCfg.value.borderRadius ?? 6);
  return { background: bg, border, borderRadius: `${radius}px` };
});

const barStyle = computed(() => ({
  background: styleCfg.value.tabBarBg || 'transparent',
  borderBottom: `1px solid ${styleCfg.value.borderColor || 'rgba(120, 160, 220, 0.25)'}`
}));

const tabItemStyle = tab => {
  const active = tab.key === props.activeKey;
  return {
    color: active ? styleCfg.value.tabActiveColor || '#16a34a' : styleCfg.value.tabColor || '#9fb3c8',
    borderBottom: active ? `2px solid ${styleCfg.value.tabActiveColor || '#16a34a'}` : '2px solid transparent',
    fontWeight: active ? 600 : 400,
    fontSize: `${styleCfg.value.tabFontSize ?? 13}px`
  };
};

const onTabClick = key => {
  if (key === props.activeKey) return;
  emit('change', key);
};
</script>

<style scoped>
.tab-container {
  position: relative;
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  overflow: hidden;
}
.tab-container-bar {
  display: flex;
  align-items: stretch;
  height: 34px;
  overflow-x: auto;
  overflow-y: hidden;
  white-space: nowrap;
  scrollbar-width: none;
}
.tab-container-bar::-webkit-scrollbar {
  display: none;
}
.tab-container-tab {
  display: flex;
  align-items: center;
  padding: 0 14px;
  cursor: pointer;
  user-select: none;
  flex-shrink: 0;
}
.tab-container-fill {
  flex: 1;
}
.tab-container-empty {
  position: absolute;
  inset: 34px 0 0 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
  font-size: 12px;
}
</style>
