// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3358 组件背景嵌套三元提取为独立语句（语义不变）
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S7773/S7767：parseInt 改 Number.parseInt；Math.random 位截断改 Math.trunc
//@AI-GEN:2026-10-30 [NEW] by [GLM] 等保2.0 B4-6 从 Editor.vue 拆出的纯函数（无组件状态依赖）

/**
 * 大屏编辑器纯展示/几何工具。
 *
 * 拆分原则：只收纳"输入即输出、不读写 ref/computed"的函数，
 * 便于单测覆盖并降低 Editor.vue 的体积；任何依赖组件状态的逻辑仍留在组件内。
 */

/** hex(#RRGGBB) → rgba(r,g,b,alpha)，非法输入原样返回 */
export const hexWithAlpha = (hex, alpha) => {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || '').trim());
  if (!m) return hex;
  const r = Number.parseInt(m[1].slice(0, 2), 16);
  const g = Number.parseInt(m[1].slice(2, 4), 16);
  const b = Number.parseInt(m[1].slice(4, 6), 16);
  return `rgba(${r},${g},${b},${alpha})`;
};

/** 矩形相交判断（含边接触视为不相交） */
export const componentOverlaps = (left, right) =>
  left.x < right.x + right.width &&
  left.x + left.width > right.x &&
  left.y < right.y + right.height &&
  left.y + left.height > right.y;

/** 组件 boxStyle → CSS，缺省回退透明 */
export const getComponentBoxStyle = comp => {
  const box = comp.props?.boxStyle || {};
  const bgOpacity = (box.bgOpacity == null ? 100 : box.bgOpacity) / 100;
  // 嵌套三元提取为独立语句（Sonar S3358）
  let background = 'transparent';
  if (box.bgColor) {
    background = hexWithAlpha(box.bgColor, bgOpacity);
  } else if (box.bgImage) {
    background = `url(${JSON.stringify(box.bgImage)}) center/100% 100% no-repeat`;
  }
  return {
    background,
    border: box.borderWidth
      ? `${box.borderWidth}px ${box.borderStyle || 'solid'} ${box.borderColor || '#303133'}`
      : 'none',
    borderRadius: (box.radius || 0) + 'px',
    opacity: 1
  };
};

/** 组件卡样式：定位 + 旋转 + boxStyle */
export const componentCardStyle = comp => {
  const layout = comp.layout || {};
  const boxCss = getComponentBoxStyle(comp);
  // @AI-GEN:2026-11-12 [FIX] by [GLM] ZR Tab 容器：外观（背景/边框/圆角）统一由 TabContainer 壳渲染，
  // 外层卡保持透明，避免 boxStyle 与页签设置两处样式源叠加出双层边框/背景
  if (comp.type === 'tab') {
    return {
      left: (layout.x ?? 24) + 'px',
      top: (layout.y ?? 24) + 'px',
      width: (layout.width ?? 300) + 'px',
      height: (layout.height ?? 100) + 'px',
      transform: `rotate(${layout.rotation || 0}deg)`,
      background: 'transparent',
      border: 'none',
      borderRadius: '0px',
      boxShadow: 'none'
    };
  }
  return {
    left: (layout.x ?? 24) + 'px',
    top: (layout.y ?? 24) + 'px',
    width: (layout.width ?? 300) + 'px',
    height: (layout.height ?? 100) + 'px',
    transform: `rotate(${layout.rotation || 0}deg)`,
    background: boxCss.background,
    border: boxCss.border,
    borderRadius: boxCss.borderRadius,
    boxShadow: 'none'
  };
};

/** 预览态组件样式（不含旋转，预览按最终落位绘制） */
export const getComponentPreviewStyle = comp => ({
  position: 'absolute',
  left: `${comp.layout?.x ?? 24}px`,
  top: `${comp.layout?.y ?? 24}px`,
  width: `${comp.layout?.width ?? 300}px`,
  height: `${comp.layout?.height ?? 100}px`,
  background: 'transparent',
  boxShadow: 'none'
});

/** 图片上传白名单：只放行常见位图，拒绝 svg 等可携带脚本的类型 */
export const IMAGE_EXT_WHITELIST = ['png', 'jpg', 'jpeg', 'gif', 'bmp', 'webp', 'ico'];
export const IMAGE_TYPE_WHITELIST = ['image/png', 'image/jpeg', 'image/gif', 'image/bmp', 'image/webp', 'image/x-icon'];
export const isWhitelistedImage = file => {
  const ext = String(file.name || '')
    .split('.')
    .pop()
    .toLowerCase();
  return IMAGE_EXT_WHITELIST.includes(ext) && IMAGE_TYPE_WHITELIST.includes(String(file.type || '').toLowerCase());
};

/** 视频上传白名单 */
export const VIDEO_EXT_WHITELIST = ['mp4', 'webm', 'ogg'];
export const VIDEO_TYPE_WHITELIST = ['video/mp4', 'video/webm', 'video/ogg'];
export const isWhitelistedVideo = file => {
  const ext = String(file.name || '')
    .split('.')
    .pop()
    .toLowerCase();
  return VIDEO_EXT_WHITELIST.includes(ext) && VIDEO_TYPE_WHITELIST.includes(String(file.type || '').toLowerCase());
};

/** UUID v4（Snowflake-inspired 占位实现，编辑器内用于前端临时 id） */
export const generateUUID = () =>
  'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
    const r = Math.trunc(Math.random() * 16);
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });

/** 图表类型 → 中文名；未知类型回退为原始 type */
export const makeGetTypeLabel = chartTypes => type => {
  const ct = (chartTypes || []).find(c => c.type === type);
  return ct ? ct.label : type;
};
