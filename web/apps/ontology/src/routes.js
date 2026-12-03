/** 企业本体中枢微应用路由表。 */
export default {
  routes: [
    {
      path: 'ontology/classes',
      name: 'ontology-ClassManage',
      component: './OntClassManage',
      meta: { title: '本体类与关系图谱', perm: 'ontology:classes:page' }
    },
    {
      path: 'ontology/bindings',
      name: 'ontology-BindingCenter',
      component: './OntBindingCenter',
      meta: { title: '绑定治理与体检中心', perm: 'ontology:bindings:page' }
    },
    {
      path: 'ontology/objects',
      name: 'ontology-ObjectExplorer',
      component: './OntObjectExplorer',
      meta: { title: '业务对象 360° 浏览器', perm: 'ontology:objects:page' }
    },
    {
      path: 'ontology/lineage',
      name: 'ontology-LineageView',
      component: './OntLineageView',
      meta: { title: '全局语义血缘图', perm: 'ontology:lineage:page' }
    },
    { path: '/ontology', redirect: 'ontology/classes' }
  ]
};
