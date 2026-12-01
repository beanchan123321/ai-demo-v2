/** 智能体中心微应用路由表（对齐 13-ai-agent-menu-seed.sql）。 */
export default {
  routes: [
    {
      path: 'agent/workbench',
      name: 'agent-Workbench',
      component: './AgentWorkbench',
      meta: { title: '多 Agent 工作台', perm: 'agent:run:view' }
    },
    {
      path: 'agent/manage',
      name: 'agent-Manage',
      component: './AgentManage',
      meta: { title: '智能体管理', perm: 'agent:manage:view' }
    },
    {
      path: 'agent/skills',
      name: 'agent-SkillManage',
      component: './SkillManage',
      meta: { title: '技能中心', perm: 'agent:skill:view' }
    },
    {
      path: 'agent/mcp-eval',
      name: 'agent-McpAndRouteEval',
      component: './McpAndRouteEval',
      meta: { title: 'MCP与路由评测', perm: 'agent:manage:view' }
    },
    { path: '/agent', redirect: 'agent/workbench' }
  ]
};
