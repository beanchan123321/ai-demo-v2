// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - 数据分析微应用路由：驾驶舱管理与模板管理
export default {
  routes: [
    {
      path: '/bi/dashboard',
      name: 'BiDashboard',
      component: './PanelList',
      meta: { title: '驾驶舱管理' }
    },
    {
      path: '/bi/template',
      name: 'BiTemplate',
      component: './TemplateList',
      meta: { title: '模板管理' }
    }
  ]
}
