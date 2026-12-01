import { createApp } from 'vue';
import { createPinia } from 'pinia';
import ElementPlus from 'element-plus';
import 'element-plus/dist/index.css';
// 多皮肤规范 §3/§5：令牌(:root 默认皮肤) → 皮肤覆盖文件 → Element Plus dark 组件变量
import '@web/shared/src/styles/tokens.css';
import '@web/shared/src/styles/skins/ocean-blue.scss';
import '@web/shared/src/styles/terminal-design.css';
import '@web/shared/styles/experience.css';
import zhCn from 'element-plus/es/locale/lang/zh-cn';
import router from './router';
import App from './App.vue';
import { registerIcons } from '@web/shared/src/icons';
import { useSkinStore } from '@web/shared/src/store/skin';
import { registerSkinChartThemes } from '@web/shared/src/utils/chartThemes';
import { useUserStore } from '@web/shared/src/store/user';
import { useSystemConfigStore } from '@web/shared/src/store/systemConfig';

// 动态 chunk 加载失败时自动刷新页面（防止浏览器缓存旧 chunk hash 导致白屏）
window.addEventListener('unhandledrejection', event => {
  const reason = event.reason;
  if (
    reason &&
    typeof reason.message === 'string' &&
    reason.message.includes('Failed to fetch dynamically imported module')
  ) {
    event.preventDefault();
    const url = new URL(window.location.href);
    if (!url.searchParams.has('_cb')) {
      url.searchParams.set('_cb', Date.now());
      window.location.replace(url.toString());
    }
  }
});

const app = createApp(App);

// 图标按需注册（89 个，见 src/icons.js）：不再全量注册 293 个，减小首屏包体
registerIcons(app);

// 使用Pinia
const pinia = createPinia();
app.use(pinia);

// 使用路由
app.use(router);

// 使用Element Plus（配置中文 locale，日历/日期选择器等组件显示中文）
app.use(ElementPlus, { locale: zhCn });

// 初始化用户信息
const userStore = useUserStore();
userStore.initUserInfo();

// 多皮肤（§5）：mount 前应用持久化皮肤，避免首屏闪色；注册管理端图表皮肤主题（FS-06）
useSkinStore().init();
registerSkinChartThemes();
// 已登录用户从服务端同步外观偏好（sys_user_skin_preference 表为准，跨设备一致）
if (userStore.token) {
  useSkinStore().syncFromServer();
}

useSystemConfigStore().ensure();

app.mount('#app');
