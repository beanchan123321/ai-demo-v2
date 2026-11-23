// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - admin-log 微应用路由：操作日志/异常日志/访问审计
export default {
  routes: [
    {
      path: '/log/operation',
      name: 'LogOperation',
      component: './OperationLog',
      meta: { title: '操作日志' }
    },
    {
      path: '/log/exception',
      name: 'LogException',
      component: './ExceptionLog',
      meta: { title: '异常日志' }
    },
    {
      path: '/log/access',
      name: 'LogAccess',
      component: './AccessLog',
      meta: { title: '访问审计' }
    }
  ]
}
