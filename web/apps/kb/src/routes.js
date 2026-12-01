/** kb 微应用路由表（文档管理与审批中心独立菜单与权限，对齐 09-kb-menu-seed.sql）。 */
export default {
  routes: [
    {
      path: 'kb/bases',
      name: 'kb-SpaceManage',
      component: './KbSpaceManage',
      meta: { title: '知识库空间', perm: 'kb:base:view' }
    },
    {
      path: 'kb/documents',
      name: 'kb-DocumentManage',
      component: './KbDocumentManage',
      meta: { title: '文档管理', perm: 'kb:doc:view' }
    },
    {
      path: 'kb/approvals',
      name: 'kb-ApprovalManage',
      component: './KbApprovalManage',
      meta: { title: '审批中心', perm: 'kb:approval:view' }
    },
    {
      path: 'ai-settings/models',
      name: 'ai-ModelManage',
      component: './AiModelManage',
      meta: { title: '模型管理', perm: 'ai:model:view' }
    },
    {
      path: 'ai-settings/guardrails',
      name: 'ai-GuardrailAndQuota',
      component: './AiGuardrailAndQuota',
      meta: { title: '护栏与配额', perm: 'ai:guardrail:view' }
    },
    {
      path: 'ai-settings/audit',
      name: 'ai-AuditDashboard',
      component: './AiAuditDashboard',
      meta: { title: '调用审计与成本', perm: 'ai:audit:view' }
    },
    {
      path: 'kb/rag-debug',
      name: 'kb-RagDebug',
      component: './KbRagDebug',
      meta: { title: 'RAG 检索调试', perm: 'kb:retrieval:debug' }
    },
    {
      path: 'kb/eval',
      name: 'kb-EvalManage',
      component: './KbEvalManage',
      meta: { title: 'RAG 评测集', perm: 'kb:eval:view' }
    },
    {
      path: 'kb/ai-models',
      redirect: '/ai-settings/models'
    },
    {
      path: 'kb/insights',
      name: 'kb-Insights',
      component: './KbInsights',
      meta: { title: '知识全景洞察', perm: 'kb:insights:view' }
    },
    {
      path: 'kb/wiki',
      name: 'kb-WikiManage',
      component: './KbWikiManage',
      meta: { title: 'LLM Wiki 管理', perm: 'kb:wiki:view' }
    },
    { path: '/kb', redirect: 'kb/bases' }
  ]
};
