// @AI-GEN:2026-11-23 [UPDATE] by [Codex] vue_developer - 数据仓库微应用路由：数据源/数据集/数据同步/物化表/SeaTunnel监控（ADV-110 61:2）
export default {
  routes: [
    {
      path: '/warehouse/datasource',
      name: 'WarehouseDatasource',
      component: './DatasourceList',
      meta: { title: '数据源', icon: 'Connection' }
    },
    {
      path: '/warehouse/dataset',
      name: 'WarehouseDataset',
      component: './DatasetList',
      meta: { title: '数据集', icon: 'Grid' }
    },
    {
      path: '/warehouse/sync',
      name: 'WarehouseSync',
      component: './SyncTaskList',
      meta: { title: '数据同步', icon: 'Refresh' }
    },
    {
      path: '/warehouse/materialized',
      name: 'WarehouseMaterialized',
      component: './MaterializedList',
      meta: { title: '物化表', icon: 'SetUp' }
    },
    {
      path: '/warehouse/seatunnel',
      name: 'WarehouseSeatunnel',
      component: './SeaTunnelMonitor',
      meta: { title: 'SeaTunnel监控', icon: 'Monitor' }
    }
  ]
}
