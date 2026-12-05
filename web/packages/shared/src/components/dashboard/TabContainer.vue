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
import {
  BI_COMPONENT_STYLE_DEFAULTS as STYLE_DEFAULTS,
  BI_DEFAULT_BORDER_COLOR
} from './biCanvasTheme';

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
    STYLE_DEFAULTS.tab.bgColor;
  const border = box.borderWidth
    ? `${box.borderWidth}px ${box.borderStyle || 'solid'} ${box.borderColor || styleCfg.value.borderColor || BI_DEFAULT_BORDER_COLOR}`
    : `1px solid ${styleCfg.value.borderColor || STYLE_DEFAULTS.tab.borderColor}`;
  const radius = (Number(box.radius) || 0) > 0 ? box.radius : (styleCfg.value.borderRadius ?? 6);
  return { background: bg, border, borderRadius: `${radius}px` };
});

const barStyle = computed(() => ({
  background: styleCfg.value.tabBarBg || 'transparent',
  borderBottom: `1px solid ${styleCfg.value.borderColor || STYLE_DEFAULTS.tab.borderColorSoft}`
}));

const tabItemStyle = tab => {
  const active = tab.key === props.activeKey;
  return {
    color: active
      ? styleCfg.value.tabActiveColor || STYLE_DEFAULTS.tab.tabActiveColor
      : styleCfg.value.tabColor || STYLE_DEFAULTS.tab.tabColor,
    borderBottom: active
      ? `2px solid ${styleCfg.value.tabActiveColor || STYLE_DEFAULTS.tab.tabActiveColor}`
      : '2px solid transparent',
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
  color: var(--ai-text-secondary);
  font-size: var(--ai-font-size-xs);
}
</style>
