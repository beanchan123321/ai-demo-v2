/** admin-api 微应用路由表（ADV-130 微应用切分，菜单与权限码对齐 sys_menu 种子）。 */
export default {
  routes: [
    {
      path: 'system/user',
      name: 'admin-api-UserList',
      component: './UserList',
      meta: { title: '用户管理', perm: 'user:view' }
    },
    {
      path: 'system/role',
      name: 'admin-api-RoleList',
      component: './RoleList',
      meta: { title: '角色管理', perm: 'role:view' }
    },
    {
      path: 'system/role-group',
      name: 'admin-api-RoleGroupList',
      component: './RoleGroupList',
      meta: { title: '角色组管理', perm: 'role-group:view' }
    },
    {
      path: 'system/menu',
      name: 'admin-api-MenuList',
      component: './MenuList',
      meta: { title: '菜单管理', perm: 'menu:view' }
    },
    {
      path: 'system/permission',
      name: 'admin-api-PermissionList',
      component: './PermissionList',
      meta: { title: '权限管理', perm: 'permission:view' }
    },
    {
      path: 'system/dept',
      name: 'admin-api-DeptList',
      component: './DeptList',
      meta: { title: '组织管理', perm: 'dept:view' }
    },
    {
      path: 'system/config',
      name: 'admin-api-SystemConfig',
      component: './SystemConfig',
      meta: { title: '系统配置' }
    },
    {
      path: 'system/message',
      name: 'admin-api-SystemMessageList',
      component: './SystemMessageList',
      meta: { title: '系统消息' }
    },
    {
      path: 'system/micro-app',
      name: 'admin-api-MicroAppManage',
      component: './MicroAppManage',
      meta: { title: '微服务管理', perm: 'micro:view' }
    },
    { path: '/system', redirect: 'system/user' },
  ]
}
