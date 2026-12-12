//! `data-warehouse` 领域 crate（1:1 迁移自 Java `api/data-warehouse`，
//! 同步引擎采用 Debezium + Redpanda + Doris Routine Load (CDC) 与直连 Doris HTTP Stream Load (Full/Incremental)）。

pub mod cdc_sync;
pub mod config;
pub mod crypto;
pub mod dataset_service;
pub mod datasource_service;
pub mod entity;
pub mod handlers;
pub mod models;
pub mod ops_service;
pub mod provider;
pub mod query_service;
pub mod semantic;
pub mod sql_guard;

pub use cdc_sync::{run_cdc_monitor_loop, CdcAndStreamSyncEngine};
pub use config::{CdcEngineConfig, DataWarehouseDomainConfig, DorisConfig, EntityGraphConfig, SeaTunnelConfig};
pub use handlers::data_warehouse_router;

use crate::crypto::DatasourceConfigCipher;
use crate::dataset_service::DatasetService;
use crate::datasource_service::DatasourceService;
use crate::entity::{EntityResolver, EntityService};
use crate::ops_service::OpsService;
use crate::provider::DatasourceProvider;
use crate::query_service::QueryAndIntelService;
use crate::semantic::SemanticService;
use admin_infra::InternalAuthConfig;
use gateway_kernel::GatewayError;
use sqlx::MySqlPool;
use std::sync::Arc;

#[derive(Clone)]
pub struct DataWarehouseState {
    pub cfg: Arc<DataWarehouseDomainConfig>,
    pub internal_auth: Arc<InternalAuthConfig>,
    pub db: MySqlPool,
    pub datasource: Arc<DatasourceService>,
    pub dataset: Arc<DatasetService>,
    pub query_intel: Arc<QueryAndIntelService>,
    pub ops: Arc<OpsService>,
    pub sync_engine: Arc<CdcAndStreamSyncEngine>,
    pub semantic: Arc<SemanticService>,
    pub entity: Arc<EntityService>,
    pub resolver: Arc<EntityResolver>,
}

pub fn init_data_warehouse(
    cfg: DataWarehouseDomainConfig,
    internal_auth: InternalAuthConfig,
    db: MySqlPool,
    doris_pool: Option<MySqlPool>,
) -> Result<DataWarehouseState, GatewayError> {
    let cfg_arc = Arc::new(cfg);
    let internal_auth_arc = Arc::new(internal_auth);
    let cipher = Arc::new(DatasourceConfigCipher::new(&cfg_arc.secret_key)?);
    let provider = Arc::new(DatasourceProvider::new(cfg_arc.clone(), doris_pool));
    let datasource = Arc::new(DatasourceService::new(
        db.clone(),
        cipher.clone(),
        provider.clone(),
    ));
    let dataset = Arc::new(DatasetService::new(
        db.clone(),
        datasource.clone(),
        provider.clone(),
        cfg_arc.clone(),
        internal_auth_arc.clone(),
    ));
    let resolver = Arc::new(EntityResolver::new(db.clone(), cfg_arc.clone()));
    let entity = Arc::new(EntityService::new(
        db.clone(),
        dataset.clone(),
        provider.clone(),
        resolver.clone(),
        cfg_arc.clone(),
        internal_auth_arc.clone(),
    ));
    let query_intel = Arc::new(QueryAndIntelService::new(
        db.clone(),
        dataset.clone(),
        provider.clone(),
        resolver.clone(),
        cfg_arc.clone(),
        internal_auth_arc.clone(),
    ));
    let sync_engine = Arc::new(CdcAndStreamSyncEngine::new(
        db.clone(),
        datasource.clone(),
        provider.clone(),
        cipher.clone(),
        cfg_arc.clone(),
    ));
    let ops = Arc::new(OpsService::new(
        db.clone(),
        dataset.clone(),
        provider,
        cipher,
        cfg_arc.clone(),
        sync_engine.clone(),
    ));

    let semantic = Arc::new(SemanticService::new(
        db.clone(),
        dataset.clone(),
        query_intel.clone(),
        cfg_arc.clone(),
        internal_auth_arc.clone(),
    ));

    Ok(DataWarehouseState {
        cfg: cfg_arc,
        internal_auth: internal_auth_arc,
        db,
        datasource,
        dataset,
        query_intel,
        ops,
        sync_engine,
        semantic,
        entity,
        resolver,
    })
}
