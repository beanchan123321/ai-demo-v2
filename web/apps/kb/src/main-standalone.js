import { createApp } from 'vue';
import { createRouter, createWebHistory } from 'vue-router';
import ElementPlus from 'element-plus';
import zhCn from 'element-plus/es/locale/lang/zh-cn';
import 'element-plus/dist/index.css';
import '@web/shared/src/styles/tokens.css';
import '@web/shared/src/styles/terminal-design.css';
import '@web/shared/styles/experience.css';

import App from './App.vue';
import routesDef from './routes';

const pages = import.meta.glob('./pages/*.vue');
const routes = (routesDef.routes || []).map((route) => {
  if (!route.component) {
    return { path: route.path, redirect: route.redirect };
  }
  return {
    path: route.path,
    name: route.name,
    meta: route.meta,
    component: pages['./pages/' + route.component.replace('./', '') + '.vue']
  };
});

const app = createApp(App);
app.use(ElementPlus, { locale: zhCn });
app.use(createRouter({ history: createWebHistory(import.meta.env.BASE_URL), routes }));
app.mount('#app');
