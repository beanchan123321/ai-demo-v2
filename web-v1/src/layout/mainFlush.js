//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
import { ref } from 'vue';

/**
 * 主内容区通栏开关：配合 AdminLayout 的 flush-main-layout 类使用。
 * 首页驾驶舱（Dashboard.vue 驾驶舱视图）等需要铺满主内容区的页面动态置位，
 * 页面离开/切回工作台视图时复位，避免普通页面丢失内边距。
 */
export const mainFlush = ref(false);

/**
 * 退出驾驶舱信号：顶栏「进入工作台」按钮自增触发，Dashboard.vue 监听后切到工作台视图。
 */
export const exitCockpitTick = ref(0);
