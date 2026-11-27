/** kb 微应用路由表（菜单与权限码对齐 09-kb-menu-seed.sql）。 */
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
      meta: { title: '文档与审批', perm: 'kb:doc:view' }
    },
    {
      path: 'kb/ontology',
      name: 'kb-OntologyManage',
      component: './OntClassManage',
      meta: { title: '本体建模', perm: 'kb:ontology:view' }
    },
    { path: '/kb', redirect: 'kb/bases' }
  ]
};
