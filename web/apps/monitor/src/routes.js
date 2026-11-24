/** monitor 微应用路由表（ADV-130 微应用切分，菜单与权限码对齐 sys_menu 种子）。 */
export default {
  routes: [
    {
      path: 'monitor/rule',
      name: 'monitor-RuleList',
      component: './RuleList',
      meta: { title: '监控规则管理', perm: 'monitor:rule:view' }
    },
    {
      path: 'monitor/channel',
      name: 'monitor-ChannelList',
      component: './ChannelList',
      meta: { title: '通知渠道配置', perm: 'monitor:channel:view' }
    },
    {
      path: 'monitor/alert-event',
      name: 'monitor-AlertEventList',
      component: './AlertEventList',
      meta: { title: '告警管理', perm: 'monitor:alert-event:view' }
    },
    {
      path: 'monitor/history',
      name: 'monitor-HistoryList',
      component: './HistoryList',
      meta: { title: '通知历史', perm: 'monitor:history:view' }
    },
    {
      path: 'monitor/log',
      name: 'monitor-LogList',
      component: './LogList',
      meta: { title: '监控执行记录' }
    },
    { path: '/monitor', redirect: 'monitor/rule' },
  ]
}
