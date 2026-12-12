//! 数据图谱（实体对齐）领域模块：
//! - `model`: 6 张实体对齐表模型、规范化规则与 HTTP DTO/VO
//! - `resolver`: 映射快照缓存、纯函数 SQL 改写（内层投影 + 过滤展开）与文本规范化/相似度
//! - `service`: 类型/实体/别名/绑定 CRUD、审批流、合并/拆分、异步扫描、规则与 AI 候选发现、图谱装配
//! - `handlers`: `/api/warehouse/entity/**` HTTP 路由处理器

pub mod handlers;
pub mod model;
pub mod resolver;
pub mod service;

pub use handlers::entity_router;
pub use model::{EntityResolutionFieldInfo, EntityResolutionInfo};
pub use resolver::{
    bigram_jaccard, build_filter_clause_with_entity, normalize_entity_text, parse_custom_filter,
    sql_literal, DatasetEntityMap, EntityResolver, FieldEntityMap, ParsedCustomFilter,
};
pub use service::EntityService;
