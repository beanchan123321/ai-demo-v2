// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控管理微应用路由（ADV-118；Figma 65:2~69:2）
export default {
  routes: [
    {
      path: '/monitor/rule',
      name: 'MonitorRule',
      component: './RuleList',
      meta: { title: '监控规则', icon: 'Monitor' }
    },
    {
      path: '/monitor/channel',
      name: 'MonitorChannel',
      component: './ChannelList',
      meta: { title: '通知渠道', icon: 'Bell' }
    },
    {
      path: '/monitor/alert',
      name: 'MonitorAlert',
      component: './AlertEventList',
      meta: { title: '告警事件', icon: 'BellFilled' }
    },
    {
      path: '/monitor/history',
      name: 'MonitorHistory',
      component: './HistoryList',
      meta: { title: '通知历史', icon: 'Document' }
    },
    {
      path: '/monitor/log',
      name: 'MonitorLog',
      component: './LogList',
      meta: { title: '监控日志', icon: 'Notebook' }
    },
    {
      path: '/monitor',
      redirect: '/monitor/rule'
    }
  ]
}
