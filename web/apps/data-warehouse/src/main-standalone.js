import { createApp } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import '@web/shared/styles/tokens.css'
import '@web/shared/styles/effects.css'
import App from './App.vue'
import routesDef from './routes'

const pages = import.meta.glob('./pages/*.vue')
const routes = (routesDef.routes || []).map((route) => ({
  path: route.path,
  name: route.name,
  component: pages['./pages/' + route.component.replace('./', '') + '.vue']
}))

const app = createApp(App)
app.use(ElementPlus, { locale: zhCn })
app.use(createRouter({ history: createWebHistory('/micro/data-warehouse/'), routes }))
app.mount('#app')
