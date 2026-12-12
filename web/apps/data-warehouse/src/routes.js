/** data-warehouse 微应用路由表（ADV-130 微应用切分，菜单与权限码对齐 sys_menu 种子）。 */
export default {
  routes: [
    {
      path: 'warehouse/datasource',
      name: 'data-warehouse-DatasourceList',
      component: './DatasourceList',
      meta: { title: '数据源', perm: 'warehouse:datasource:manage' }
    },
    {
      path: 'warehouse/dataset',
      name: 'data-warehouse-DatasetList',
      component: './DatasetList',
      meta: { title: '数据集', perm: 'warehouse:dataset:manage' }
    },
    {
      path: 'warehouse/sync',
      name: 'data-warehouse-SyncTaskList',
      component: './SyncTaskList',
      meta: { title: '数据同步', perm: 'warehouse:sync:manage' }
    },
    {
      path: 'warehouse/seatunnel',
      name: 'data-warehouse-SeaTunnelMonitor',
      component: './SeaTunnelMonitor',
      meta: { title: 'SeaTunnel 监控', perm: 'warehouse:seatunnel:manage' }
    },
    {
      path: 'warehouse/materialized',
      name: 'data-warehouse-MaterializedList',
      component: './MaterializedList',
      meta: { title: '物化表配置', perm: 'warehouse:materialized:manage' }
    },
    {
      path: 'warehouse/semantic',
      name: 'data-warehouse-SemanticLayerManage',
      component: './SemanticLayerManage',
      meta: { title: '语义层管理', perm: 'warehouse:semantic:manage' }
    },
    {
      path: 'warehouse/entity',
      name: 'data-warehouse-EntityGraph',
      component: './EntityGraph',
      meta: { title: '数据图谱', perm: 'warehouse:entity:manage' }
    },
    { path: '/warehouse', redirect: 'warehouse/datasource' },
  ]
}
