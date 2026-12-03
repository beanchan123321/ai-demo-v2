/** admin-log 微应用路由表（ADV-130 微应用切分，菜单与权限码对齐 sys_menu 种子）。 */
export default {
  routes: [
    {
      path: 'log/operation',
      name: 'admin-log-OperationLog',
      component: './OperationLog',
      meta: { title: '操作日志' }
    },
    {
      path: 'log/exception',
      name: 'admin-log-ExceptionLog',
      component: './ExceptionLog',
      meta: { title: '异常日志' }
    },
    {
      path: 'log/access',
      name: 'admin-log-AccessAuditLog',
      component: './AccessAuditLog',
      meta: { title: '访问审计' }
    },
    {
      path: 'log/security-audit',
      name: 'admin-log-SecurityAuditLog',
      component: './SecurityAuditLog',
      meta: { title: '安全审计日志' }
    },
    { path: '/log', redirect: 'log/operation' },
  ]
}
