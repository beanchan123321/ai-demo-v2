<!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（边框装饰 SVG 预设库：currentColor 换色，铺满容器）-->
<template>
  <!-- @AI-GEN:2026-11-18 [FIX] Sonar ImgWithoutAlt：纯装饰边框 SVG，对读屏隐藏 -->
  <svg
    class="decoration-preset"
    :viewBox="`0 0 400 ${height}`"
    preserveAspectRatio="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
    role="presentation"
  >
    <!-- tech-1：四角折角框 -->
    <template v-if="preset === 'tech-1'">
      <path d="M0 24 L0 0 L24 0" fill="none" :stroke="color" stroke-width="3" />
      <path d="M376 0 L400 0 L400 24" fill="none" :stroke="color" stroke-width="3" />
      <path d="M400 216 L400 240 L376 240" fill="none" :stroke="color" stroke-width="3" />
      <path d="M24 240 L0 240 L0 216" fill="none" :stroke="color" stroke-width="3" />
      <rect x="4" y="4" width="392" height="232" fill="none" :stroke="color" stroke-width="1" opacity="0.4" />
    </template>
    <!-- tech-2：上下亮线 + 两端斜切 -->
    <template v-else-if="preset === 'tech-2'">
      <path d="M0 2 L180 2 L192 10" fill="none" :stroke="color" stroke-width="2" />
      <path d="M220 10 L232 2 L400 2" fill="none" :stroke="color" stroke-width="2" />
      <path d="M0 238 L400 238" fill="none" :stroke="color" stroke-width="1" opacity="0.5" />
      <circle cx="200" cy="2" r="4" :fill="color" />
    </template>
    <!-- frame：细实线全框 -->
    <template v-else-if="preset === 'frame'">
      <rect x="1" y="1" width="398" height="238" fill="none" :stroke="color" stroke-width="2" />
    </template>
    <!-- dashed：虚线全框 -->
    <template v-else-if="preset === 'dashed'">
      <rect x="2" y="2" width="396" height="236" fill="none" :stroke="color" stroke-width="2" stroke-dasharray="10 6" />
    </template>
    <!-- corners-dot：圆点四角 -->
    <template v-else-if="preset === 'corners-dot'">
      <circle cx="10" cy="10" r="5" fill="none" :stroke="color" stroke-width="2" />
      <circle cx="390" cy="10" r="5" fill="none" :stroke="color" stroke-width="2" />
      <circle cx="10" cy="230" r="5" fill="none" :stroke="color" stroke-width="2" />
      <circle cx="390" cy="230" r="5" fill="none" :stroke="color" stroke-width="2" />
      <rect x="16" y="4" width="368" height="232" fill="none" :stroke="color" stroke-width="1" opacity="0.3" />
    </template>
    <!-- tech-3：双线框 + 顶部标签条 -->
    <template v-else>
      <rect x="2" y="2" width="396" height="236" fill="none" :stroke="color" stroke-width="1.5" opacity="0.7" />
      <path d="M0 0 L140 0 L160 22 L0 22 Z" :fill="color" opacity="0.85" />
    </template>
  </svg>
</template>

<script setup>
//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR
defineProps({
  preset: { type: String, default: 'tech-1' },
  color: { type: String, default: '#2e7cf6' },
  height: { type: Number, default: 240 }
});
</script>

<style scoped>
.decoration-preset {
  width: 100%;
  height: 100%;
  display: block;
  pointer-events: none;
}
</style>
