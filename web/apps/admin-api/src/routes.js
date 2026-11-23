// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - 系统管理微应用路由清单（路径/名称/标题严格对齐 API-CONTRACT）
export default {
  routes: [
    { path: '/system/user', name: 'UserList', component: './UserList', meta: { title: '用户管理' } },
    { path: '/system/role', name: 'RoleList', component: './RoleList', meta: { title: '角色管理' } },
    { path: '/system/role-group', name: 'RoleGroupList', component: './RoleGroupList', meta: { title: '角色组管理' } },
    { path: '/system/menu', name: 'MenuList', component: './MenuList', meta: { title: '菜单管理' } },
    { path: '/system/permission', name: 'PermissionList', component: './PermissionList', meta: { title: '权限管理' } },
    { path: '/system/dept', name: 'DeptList', component: './DeptList', meta: { title: '组织管理' } },
    { path: '/system/config', name: 'SystemConfig', component: './SystemConfig', meta: { title: '系统配置' } },
    { path: '/system/message', name: 'SystemMessageList', component: './SystemMessageList', meta: { title: '系统消息' } },
    { path: '/system/micro-app', name: 'MicroAppManage', component: './MicroAppManage', meta: { title: '微服务管理' } }
  ]
}
