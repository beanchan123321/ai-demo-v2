/** data-bi 微应用路由表（ADV-130 微应用切分，菜单与权限码对齐 sys_menu 种子）。 */
export default {
  routes: [
    {
      path: 'bi/dashboard',
      name: 'data-bi-BiDashboard',
      component: './BiDashboard',
      meta: { title: 'BI看板管理', perm: 'bi:panel:list' }
    },
    {
      path: 'bi/dashboard/editor/:id?',
      name: 'data-bi-BiDashboardEditor',
      component: './BiDashboardEditor',
      meta: { title: 'BI看板编辑器' }
    },
    {
      path: 'bi/template',
      name: 'data-bi-BiTemplate',
      component: './BiTemplate',
      meta: { title: '模板管理', perm: 'bi:template:view' }
    },
    {
      path: 'bi/permission',
      name: 'data-bi-BiPermission',
      component: './BiPermission',
      meta: { title: '数据权限配置', perm: ['bi:permission:row', 'bi:permission:field'] }
    },
    {
      path: 'bi/meeting-board',
      name: 'data-bi-BiMeetingBoard',
      component: './BiMeetingBoard',
      meta: { title: '会议看板' }
    },
    { path: '/bi', redirect: 'bi/dashboard' },
    { path: '/bi/view/:linkId', name: 'BiPublicView', component: './BiViewPanel', meta: { title: 'BI看板查看' } },
    { path: '/bi/published/:panelId', name: 'BiAuthorizedView', component: './BiViewPanel', meta: { title: 'BI看板查看', requiresAuth: true } },
  ]
}
