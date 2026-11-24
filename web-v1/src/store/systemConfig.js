// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6582 判空调用改可选链（语义不变）
// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置全局 store：登录页/布局/标题共用）
// @AI-GEN:2026-11-17 [MOD] by [GLM] ZR（新增 system.logo：侧边栏 Logo 可配置，留空回退内置默认图）
import { defineStore } from 'pinia';
import { getPublicConfig } from '@/api/systemConfig';
import { formatDateTime } from '@/utils/formatDate';
import defaultLogo from '@/assets/brand/state-grid-logo.png';

/** 硬编码兜底值：公开配置接口不可用时系统仍可展示（降级策略） */
export const SYSTEM_DEFAULTS = {
  name: 'AI Admin',
  fullName: 'AI Admin管理系统',
  version: '',
  copyright: '',
  logo: '',
  backendVersion: '',
  backendBuildTime: '',
  loaded: false
};

/**
 * 把系统 Logo 同步到浏览器页签图标（favicon）。
 * @AI-GEN:2026-11-17 [NEW] by [GLM] ZR（系统 Logo 同时应用于浏览器页签；未配置时用内置默认图）
 */
function applyFavicon(src) {
  if (typeof document === 'undefined' || !src) return;
  let link = document.querySelector("link[rel='icon']") || document.querySelector("link[rel~='icon']");
  if (!link) {
    link = document.createElement('link');
    link.rel = 'icon';
    document.head.appendChild(link);
  }
  link.href = src;
  const dataMime = /^data:(image\/[a-z0-9.+-]+);base64/i.exec(src);
  if (dataMime) {
    link.type = dataMime[1];
    return;
  }
  const ext = (src.match(/\.([a-z0-9]+)(?:[?#]|$)/i) || [])[1]?.toLowerCase();
  const typeMap = {
    svg: 'image/svg+xml',
    png: 'image/png',
    jpg: 'image/jpeg',
    jpeg: 'image/jpeg',
    webp: 'image/webp',
    gif: 'image/gif',
    ico: 'image/x-icon'
  };
  if (typeMap[ext]) link.type = typeMap[ext];
  else link.removeAttribute('type');
}

export const useSystemConfigStore = defineStore('systemConfig', {
  state: () => ({ ...SYSTEM_DEFAULTS, loading: false }),
  getters: {
    /** 浏览器标题后缀：有名称用名称，否则空 */
    titleSuffix: s => (s.fullName ? ` - ${s.fullName}` : ''),
    /** 登录页大标题 */
    loginTitle: s => s.fullName || SYSTEM_DEFAULTS.fullName,
    /** 版权是否已配置（未配置不渲染占位） */
    hasCopyright: s => !!(s.copyright?.trim()),
    /** 侧边栏 Logo：系统配置有值用配置值（data URI/URL），否则用内置默认图 */
    logoSrc: s => s.logo || defaultLogo
  },
  actions: {
    /** 启动/登录页各调一次；失败静默降级（不阻塞页面） */
    async ensure() {
      if (this.loaded || this.loading) return;
      this.loading = true;
      try {
        const res = await getPublicConfig();
        const data = res.data || {};
        const cfg = data.configs || {};
        const build = data.build || {};
        const rawName = (cfg['system.name'] || '').trim();
        this.name = rawName || SYSTEM_DEFAULTS.name;
        // "XX管理系统"做全称；若名称本身已含"系统/平台"后缀则不再拼接
        this.fullName = /系统$|平台$/.test(this.name) ? this.name : `${this.name}管理系统`;
        this.version = (cfg['system.version'] || '').trim();
        this.copyright = (cfg['system.copyright'] || '').trim();
        this.logo = (cfg['system.logo'] || '').trim();
        this.backendVersion = build.version || '';
        // build.time 为 UTC ISO 串（BuildProperties.getTime().toString()），formatDateTime 转本地时区统一格式 //@AI-GEN:2026-11-12 [MOD] by [GLM] ZR
        this.backendBuildTime = formatDateTime(build.time || '');
        this.loaded = true;
        // 系统 Logo 同步到浏览器页签（自定义 Logo 或内置默认图）
        applyFavicon(this.logoSrc);
        // 刷新当前标签 title（beforeEach 在本 store 加载完成前已用兜底名设置）
        // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR
        if (typeof document !== 'undefined' && document.title.includes(' - ')) {
          document.title = document.title.replace(/ - .*$/, this.titleSuffix);
        }
      } catch (e) {
        // 静默降级为默认值；控制台留痕便于排查
        console.warn('[systemConfig] 公开配置加载失败，使用默认值:', e?.message || e);
        // 配置不可用时页签仍展示内置默认 Logo
        applyFavicon(defaultLogo);
      } finally {
        this.loading = false;
      }
    },

    /** 系统配置保存后强制重拉（忽略 loaded 缓存），使侧栏品牌名/浏览器标题即时生效 */
    async reload() {
      this.loaded = false;
      await this.ensure();
    }
  }
});
