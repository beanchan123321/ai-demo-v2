/**
 * 皮肤注册表与切换逻辑 — 多皮肤规范 docs/frontend/多皮肤切换规范.md §4/§5。
 *
 * 职责边界：
 *   - 本文件是 localStorage 键 `ai-skin` 的唯一读写入口（FS-11）；
 *   - DOM 应用（html[data-skin] / html.dark）只有 applySkin 一处；
 *   - resolveSkin 为纯函数，便于单测（tests/unit/skin.spec.js）。
 *
 * 皮肤文件本身只含令牌覆盖（FS-01/FS-02），见 styles/skins/*.scss。
 */

/** 皮肤注册表：用户菜单「外观」与主题注册都以此为准（新增皮肤只需在此登记 + 建皮肤文件） */
// 深色皮肤已于 2026-11-15 按用户要求下线：历史 skin_id='dark'（localStorage/DB）由 resolveSkin 自动回落默认皮肤
// @AI-GEN:2026-11-15 [MOD] by [GLM] CHB（去除深色皮肤）
export const SKINS = [
  { id: 'national-green', label: '国网绿', dark: false },
  { id: 'ocean-blue', label: '海洋蓝', dark: false }
];

export const DEFAULT_SKIN_ID = 'national-green';
export const STORAGE_KEY = 'ai-skin';

/** 纯函数：非法/缺省皮肤 ID 归一到默认皮肤 */
export function resolveSkin(id) {
  return SKINS.find(s => s.id === id) || SKINS[0];
}

/** 纯函数：读 localStorage（容错，畸形值归默认） */
export function readStoredSkinId() {
  try {
    return resolveSkin(localStorage.getItem(STORAGE_KEY)).id;
  } catch {
    return DEFAULT_SKIN_ID;
  }
}

/**
 * 把皮肤落到 DOM：html[data-skin=<id>]；dark 皮肤同时挂 html.dark
 * （Element Plus dark 组件变量按 html.dark 生效）。
 */
export function applySkin(id) {
  const skin = resolveSkin(id);
  if (typeof document === 'undefined') return skin;
  const el = document.documentElement;
  el.dataset.skin = skin.id;
  el.classList.toggle('dark', !!skin.dark);
  return skin;
}

/** 启动时调用：读持久化并应用（pinia 就绪前后都可安全调用） */
export function initSkin() {
  return applySkin(readStoredSkinId());
}

/** Pinia store：给用户菜单等 UI 提供响应式状态 */
import { defineStore } from 'pinia';
import { ref } from 'vue';
import { fetchSkinPreference, saveSkinPreference } from '@/api/user';

export const useSkinStore = defineStore('skin', () => {
  const skinId = ref(readStoredSkinId());

  function init() {
    const id = readStoredSkinId();
    skinId.value = applySkin(id).id;
    // 多标签页同步：其他标签切换皮肤时本页跟随（FS-11）
    if (typeof window !== 'undefined' && !window.__aiSkinStorageBound) {
      window.addEventListener('storage', e => {
        if (e.key === STORAGE_KEY) {
          skinId.value = applySkin(e.newValue).id;
        }
      });
      window.__aiSkinStorageBound = true;
    }
    return skinId.value;
  }

  /**
   * 从服务端拉取当前用户皮肤偏好（sys_user_skin_preference 表）并应用。
   * 本地 localStorage 负责首屏无闪色；服务端是跨设备/跨浏览器的权威偏好。
   * 未登录/网络失败静默忽略（保持本地值）//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观偏好入库）
   */
  async function syncFromServer() {
    try {
      const res = await fetchSkinPreference();
      const id = res?.data?.skinId;
      if (id && resolveSkin(id).id === id) {
        skinId.value = applySkin(id).id;
        try {
          localStorage.setItem(STORAGE_KEY, skinId.value);
        } catch {
          /* 忽略 */
        }
      }
    } catch {
      /* 未登录 / 接口不可用：保留本地值 */
    }
    return skinId.value;
  }

  /** 切换皮肤：立即生效 + 本地持久化 + 登录态下异步回写服务端（失败静默，本地已生效） */
  function setSkin(id) {
    skinId.value = applySkin(id).id;
    try {
      localStorage.setItem(STORAGE_KEY, skinId.value);
    } catch {
      /* 隐私模式等场景持久化失败不阻断切换 */
    }
    saveSkinPreference(skinId.value).catch(() => {});
    return skinId.value;
  }

  // SKINS 必须由 store 暴露：AdminLayout 外观弹窗用 skinStore.SKINS 渲染选项，
  // 此前未暴露导致弹窗内 0 个选项、外观无法切换 //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB
  return { skinId, SKINS, init, setSkin, syncFromServer };
});
