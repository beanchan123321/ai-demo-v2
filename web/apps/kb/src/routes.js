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
      path: 'kb/ontology',
      name: 'kb-OntologyManage',
      component: './OntClassManage',
      meta: { title: '本体建模', perm: 'kb:ontology:view' }
    },
    {
      path: 'kb/approvals',
      name: 'kb-ApprovalManage',
      component: './KbApprovalManage',
      meta: { title: '审批中心', perm: 'kb:approval:view' }
    },
    {
      path: 'kb/ai-models',
      name: 'kb-AiModelManage',
      component: './AiModelManage',
      meta: { title: 'AI 模型配置', perm: 'kb:ai-model:view' }
    },
    { path: '/kb', redirect: 'kb/bases' }
  ]
};
