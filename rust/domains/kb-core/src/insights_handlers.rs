//! 知识全景洞察统计处理器（`/api/kb/insights/**`）。
//!
//! 1:1 对齐 Java `KbInsightsController` 与 `KbInsightsService`：
//! - `GET/POST /api/kb/insights/overview`（文档/Wiki/分类/分块 KPI 与日趋势）；
//! - `GET/POST /api/kb/insights/category-distribution`（空间-分类树文档占比、空置与陈旧标定）；
//! - `GET/POST /api/kb/insights/keyword-distribution`（高频关键词分布与示例文档）；
//! - `GET/POST /api/kb/insights/content-distribution`（文件类型、审批/同步状态、切片密度、周趋势）；
//! - `GET/POST /api/kb/insights/topic-graph`（节点数 `<= 80` 的轻量主题关联图）。

use crate::acl::extract_kb_caller;
use crate::KbState;
use axum::extract::{Query, State};
use axum::http::HeaderMap;
use axum::routing::get;
use axum::{Json, Router};
use chrono::{NaiveDateTime, Utc};
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use sqlx::{MySql, QueryBuilder, Row};
use std::collections::{BTreeMap, HashMap};
use std::sync::Arc;

/// 注册 `/api/kb/insights/**` 路由（同时兼容 GET 与 POST）。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route(
            "/api/kb/insights/overview",
            get(overview_get).post(overview_post),
        )
        .route(
            "/api/kb/insights/category-distribution",
            get(category_dist_get).post(category_dist_post),
        )
        .route(
            "/api/kb/insights/keyword-distribution",
            get(keyword_dist_get).post(keyword_dist_post),
        )
        .route(
            "/api/kb/insights/content-distribution",
            get(content_dist_get).post(content_dist_post),
        )
        .route(
            "/api/kb/insights/topic-graph",
            get(topic_graph_get).post(topic_graph_post),
        )
        .with_state(state)
}

#[derive(Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct InsightsReq {
    pub kb_id: Option<i64>,
    pub days: Option<i64>,
    pub top_n: Option<usize>,
    pub max_nodes: Option<usize>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DailyTrend {
    pub date: String,
    pub doc_count: i64,
    pub wiki_count: i64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InsightsOverviewVO {
    pub total_documents: i64,
    pub published_wikis: i64,
    pub total_wikis: i64,
    pub covered_categories: i64,
    pub total_categories: i64,
    pub total_chunks: i64,
    pub recent_docs_7d: i64,
    pub recent_docs_30d: i64,
    pub daily_trends: Vec<DailyTrend>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CategoryNodeVO {
    pub id: i64,
    pub parent_id: i64,
    pub name: String,
    pub doc_count: i64,
    pub percentage: f64,
    pub empty: bool,
    pub stale: bool,
    pub last_updated_at: Option<NaiveDateTime>,
    pub children: Vec<CategoryNodeVO>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SpaceCategoryItem {
    pub kb_id: i64,
    pub kb_name: String,
    pub total_docs: i64,
    pub categories: Vec<CategoryNodeVO>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CategoryDistributionVO {
    pub items: Vec<SpaceCategoryItem>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KeywordItem {
    pub keyword: String,
    pub weight: f64,
    pub doc_count: i64,
    pub wiki_count: i64,
    pub sample_doc_ids: Vec<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KeywordDistributionVO {
    pub source_mode: String,
    pub keywords: Vec<KeywordItem>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BucketCount {
    pub name: String,
    pub count: i64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PeriodTrend {
    pub period: String,
    pub doc_count: i64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ContentDistributionVO {
    pub file_types: Vec<BucketCount>,
    pub approval_statuses: Vec<BucketCount>,
    pub sync_statuses: Vec<BucketCount>,
    pub chunk_density: Vec<BucketCount>,
    pub weekly_trends: Vec<PeriodTrend>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GraphNode {
    pub id: String,
    pub label: String,
    pub category: String,
    pub value: f64,
    pub kb_id: Option<i64>,
    pub ref_id: Option<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GraphLink {
    pub source: String,
    pub target: String,
    pub relation: String,
    pub weight: f64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TopicGraphVO {
    pub truncated: bool,
    pub nodes: Vec<GraphNode>,
    pub links: Vec<GraphLink>,
}

async fn overview_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<InsightsReq>,
) -> Result<Json<ApiResponse<InsightsOverviewVO>>, GatewayError> {
    overview_impl(&state, &headers, req).await
}

async fn overview_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<InsightsReq>>,
) -> Result<Json<ApiResponse<InsightsOverviewVO>>, GatewayError> {
    overview_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn overview_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: InsightsReq,
) -> Result<Json<ApiResponse<InsightsOverviewVO>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let days = req.days.unwrap_or(30).clamp(1, 365);

    let total_documents = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_document WHERE tenant_id = ",
        " AND deleted = 0",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let published_wikis = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_wiki_page WHERE tenant_id = ",
        " AND deleted = 0 AND approval_status = 'APPROVED'",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let total_wikis = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_wiki_page WHERE tenant_id = ",
        " AND deleted = 0",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let total_categories = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_category WHERE tenant_id = ",
        " AND deleted = 0",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let covered_categories = count_with_optional_kb(
        state,
        "SELECT COUNT(DISTINCT category_id) FROM kb_document WHERE tenant_id = ",
        " AND deleted = 0 AND category_id IS NOT NULL",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let total_chunks: i64 = {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT COUNT(1) FROM kb_chunk c JOIN kb_document d ON c.doc_id = d.id \
             WHERE c.tenant_id = ",
        );
        qb.push_bind(caller.tenant_id)
            .push(" AND c.deleted = 0 AND d.deleted = 0");
        if let Some(id) = req.kb_id.filter(|&v| v > 0) {
            qb.push(" AND d.kb_id = ").push_bind(id);
        }
        qb.build_query_scalar()
            .fetch_one(&state.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计查询失败: {}", e)))?
    };

    let recent_docs_7d = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_document WHERE tenant_id = ",
        " AND deleted = 0 AND created_at >= DATE_SUB(NOW(), INTERVAL 7 DAY)",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let recent_docs_30d = count_with_optional_kb(
        state,
        "SELECT COUNT(1) FROM kb_document WHERE tenant_id = ",
        " AND deleted = 0 AND created_at >= DATE_SUB(NOW(), INTERVAL 30 DAY)",
        caller.tenant_id,
        req.kb_id,
    )
    .await?;

    let mut trend_map: BTreeMap<String, (i64, i64)> = BTreeMap::new();

    let mut doc_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS d, COUNT(1) AS cnt \
         FROM kb_document WHERE tenant_id = ",
    );
    doc_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0 AND created_at >= DATE_SUB(NOW(), INTERVAL ")
        .push_bind(days)
        .push(" DAY)");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        doc_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    doc_qb.push(" GROUP BY d ORDER BY d ASC");
    let doc_rows = doc_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询文档日趋势失败: {}", e)))?;
    for r in doc_rows {
        let d: String = r.get("d");
        let cnt: i64 = r.get("cnt");
        trend_map.entry(d).or_insert((0, 0)).0 = cnt;
    }

    let mut wiki_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS d, COUNT(1) AS cnt \
         FROM kb_wiki_page WHERE tenant_id = ",
    );
    wiki_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0 AND created_at >= DATE_SUB(NOW(), INTERVAL ")
        .push_bind(days)
        .push(" DAY)");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        wiki_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    wiki_qb.push(" GROUP BY d ORDER BY d ASC");
    let wiki_rows = wiki_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 Wiki 日趋势失败: {}", e)))?;
    for r in wiki_rows {
        let d: String = r.get("d");
        let cnt: i64 = r.get("cnt");
        trend_map.entry(d).or_insert((0, 0)).1 = cnt;
    }

    let daily_trends = trend_map
        .into_iter()
        .map(|(date, (doc_count, wiki_count))| DailyTrend {
            date,
            doc_count,
            wiki_count,
        })
        .collect();

    Ok(Json(ApiResponse::ok(InsightsOverviewVO {
        total_documents,
        published_wikis,
        total_wikis,
        covered_categories,
        total_categories,
        total_chunks,
        recent_docs_7d,
        recent_docs_30d,
        daily_trends,
    })))
}

async fn category_dist_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<InsightsReq>,
) -> Result<Json<ApiResponse<CategoryDistributionVO>>, GatewayError> {
    category_dist_impl(&state, &headers, req).await
}

async fn category_dist_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<InsightsReq>>,
) -> Result<Json<ApiResponse<CategoryDistributionVO>>, GatewayError> {
    category_dist_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn category_dist_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: InsightsReq,
) -> Result<Json<ApiResponse<CategoryDistributionVO>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;

    let mut base_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id, name FROM kb_base WHERE tenant_id = ");
    base_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        base_qb.push(" AND id = ").push_bind(kb_id);
    }
    base_qb.push(" ORDER BY id ASC");

    let bases = base_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询知识空间失败: {}", e)))?;

    let mut cat_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, kb_id, parent_id, name FROM kb_category WHERE tenant_id = ",
    );
    cat_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        cat_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    cat_qb.push(" ORDER BY sort_order ASC, id ASC");
    let cat_rows = cat_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询分类失败: {}", e)))?;

    let mut stat_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT kb_id, category_id, COUNT(1) AS cnt, MAX(updated_at) AS last_upd \
         FROM kb_document WHERE tenant_id = ",
    );
    stat_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        stat_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    stat_qb.push(" GROUP BY kb_id, category_id");
    let stat_rows = stat_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("统计分类文档数失败: {}", e)))?;

    let mut kb_totals: HashMap<i64, i64> = HashMap::new();
    let mut cat_stats: HashMap<i64, (i64, Option<NaiveDateTime>)> = HashMap::new();
    for r in stat_rows {
        let kb_id: i64 = r.get("kb_id");
        let cnt: i64 = r.get("cnt");
        *kb_totals.entry(kb_id).or_insert(0) += cnt;
        if let Some(cid) = r.try_get::<Option<i64>, _>("category_id").ok().flatten() {
            cat_stats.insert(cid, (cnt, r.try_get("last_upd").ok().flatten()));
        }
    }

    let stale_cutoff = Utc::now().naive_utc() - chrono::Duration::days(90);
    let mut items = Vec::with_capacity(bases.len());
    for b in bases {
        let kb_id: i64 = b.get("id");
        let kb_name: String = b.get("name");
        let total_docs = *kb_totals.get(&kb_id).unwrap_or(&0);

        let kb_cats: Vec<(i64, i64, String)> = cat_rows
            .iter()
            .filter(|r| r.get::<i64, _>("kb_id") == kb_id)
            .map(|r| (r.get("id"), r.get("parent_id"), r.get("name")))
            .collect();

        let tree = build_category_tree(0, &kb_cats, &cat_stats, total_docs, stale_cutoff);
        items.push(SpaceCategoryItem {
            kb_id,
            kb_name,
            total_docs,
            categories: tree,
        });
    }

    Ok(Json(ApiResponse::ok(CategoryDistributionVO { items })))
}

fn build_category_tree(
    parent_id: i64,
    all: &[(i64, i64, String)],
    stats: &HashMap<i64, (i64, Option<NaiveDateTime>)>,
    total_docs: i64,
    stale_cutoff: NaiveDateTime,
) -> Vec<CategoryNodeVO> {
    let mut nodes = Vec::new();
    for (id, pid, name) in all {
        if *pid != parent_id {
            continue;
        }
        let children = build_category_tree(*id, all, stats, total_docs, stale_cutoff);
        let (doc_count, last_updated_at) = stats.get(id).cloned().unwrap_or((0, None));
        let percentage = if total_docs > 0 {
            ((doc_count as f64 / total_docs as f64) * 10000.0).round() / 100.0
        } else {
            0.0
        };
        let empty = doc_count == 0;
        let stale = last_updated_at.is_some_and(|dt| dt < stale_cutoff);
        nodes.push(CategoryNodeVO {
            id: *id,
            parent_id: *pid,
            name: name.clone(),
            doc_count,
            percentage,
            empty,
            stale,
            last_updated_at,
            children,
        });
    }
    nodes
}

async fn keyword_dist_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<InsightsReq>,
) -> Result<Json<ApiResponse<KeywordDistributionVO>>, GatewayError> {
    keyword_dist_impl(&state, &headers, req).await
}

async fn keyword_dist_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<InsightsReq>>,
) -> Result<Json<ApiResponse<KeywordDistributionVO>>, GatewayError> {
    keyword_dist_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn keyword_dist_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: InsightsReq,
) -> Result<Json<ApiResponse<KeywordDistributionVO>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let top_n = req.top_n.unwrap_or(30).clamp(1, 100);

    if let Ok(es_buckets) = state
        .es
        .aggregate_top_keywords(caller.tenant_id, req.kb_id, top_n)
        .await
    {
        if !es_buckets.is_empty() {
            let keywords = es_buckets
                .into_iter()
                .map(|(keyword, doc_count)| KeywordItem {
                    keyword,
                    weight: doc_count as f64,
                    doc_count,
                    wiki_count: 0,
                    sample_doc_ids: Vec::new(),
                })
                .collect();
            return Ok(Json(ApiResponse::ok(KeywordDistributionVO {
                source_mode: "ES".to_string(),
                keywords,
            })));
        }
    }

    let mut doc_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id, title FROM kb_document WHERE tenant_id = ");
    doc_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        doc_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    doc_qb.push(" ORDER BY updated_at DESC LIMIT 500");
    let doc_rows = doc_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询文档标题失败: {}", e)))?;

    let mut wiki_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT title FROM kb_wiki_page WHERE tenant_id = ");
    wiki_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        wiki_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    wiki_qb.push(" ORDER BY updated_at DESC LIMIT 300");
    let wiki_rows = wiki_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 Wiki 标题失败: {}", e)))?;

    let mut kw_map: HashMap<String, (i64, i64, Vec<i64>)> = HashMap::new();
    for r in doc_rows {
        let doc_id: i64 = r.get("id");
        let title: String = r.get("title");
        for tok in split_title_keywords(&title) {
            let entry = kw_map.entry(tok).or_insert_with(|| (0, 0, Vec::new()));
            entry.0 += 1;
            if entry.2.len() < 5 && !entry.2.contains(&doc_id) {
                entry.2.push(doc_id);
            }
        }
    }
    for r in wiki_rows {
        let title: String = r.get("title");
        for tok in split_title_keywords(&title) {
            let entry = kw_map.entry(tok).or_insert_with(|| (0, 0, Vec::new()));
            entry.1 += 1;
        }
    }

    let mut items: Vec<KeywordItem> = kw_map
        .into_iter()
        .map(|(keyword, (doc_count, wiki_count, sample_doc_ids))| KeywordItem {
            keyword,
            weight: doc_count as f64 + wiki_count as f64 * 1.5,
            doc_count,
            wiki_count,
            sample_doc_ids,
        })
        .collect();
    items.sort_by(|a, b| {
        b.weight
            .partial_cmp(&a.weight)
            .unwrap_or(std::cmp::Ordering::Equal)
    });
    items.truncate(top_n);

    Ok(Json(ApiResponse::ok(KeywordDistributionVO {
        source_mode: "DB_FALLBACK".to_string(),
        keywords: items,
    })))
}

fn split_title_keywords(title: &str) -> Vec<String> {
    title
        .split(|c: char| {
            c.is_whitespace()
                || matches!(
                    c,
                    '-' | '_' | '/' | '·' | '（' | '）' | '(' | ')' | '【' | '】' | '[' | ']' | ':' | '：' | '.'
                )
        })
        .map(str::trim)
        .filter(|s| s.chars().count() >= 2 && s.chars().count() <= 24)
        .filter(|s| !matches!(s.to_lowercase().as_str(), "pdf" | "docx" | "md" | "txt" | "xlsx"))
        .map(ToString::to_string)
        .collect()
}

async fn content_dist_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<InsightsReq>,
) -> Result<Json<ApiResponse<ContentDistributionVO>>, GatewayError> {
    content_dist_impl(&state, &headers, req).await
}

async fn content_dist_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<InsightsReq>>,
) -> Result<Json<ApiResponse<ContentDistributionVO>>, GatewayError> {
    content_dist_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn content_dist_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: InsightsReq,
) -> Result<Json<ApiResponse<ContentDistributionVO>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let days = req.days.unwrap_or(90).clamp(7, 365);

    let file_types = group_doc_column(state, caller.tenant_id, req.kb_id, "file_type").await?;
    let approval_statuses =
        group_doc_column(state, caller.tenant_id, req.kb_id, "approval_status").await?;
    let sync_statuses = group_doc_column(state, caller.tenant_id, req.kb_id, "sync_status").await?;

    let mut density_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT COALESCE(c.cnt, 0) AS chunk_count \
         FROM kb_document d \
         LEFT JOIN ( \
             SELECT doc_id, COUNT(1) AS cnt \
             FROM kb_chunk WHERE tenant_id = ",
    );
    density_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0 GROUP BY doc_id) c ON c.doc_id = d.id WHERE d.tenant_id = ")
        .push_bind(caller.tenant_id)
        .push(" AND d.deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        density_qb.push(" AND d.kb_id = ").push_bind(kb_id);
    }
    let density_rows = density_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询切片密度失败: {}", e)))?;

    let (mut b0, mut b1_5, mut b6_20, mut b21) = (0i64, 0i64, 0i64, 0i64);
    for r in density_rows {
        let cnt: i64 = r.try_get("chunk_count").unwrap_or(0);
        match cnt {
            ..=0 => b0 += 1,
            1..=5 => b1_5 += 1,
            6..=20 => b6_20 += 1,
            _ => b21 += 1,
        }
    }
    let chunk_density = vec![
        BucketCount { name: "0".to_string(), count: b0 },
        BucketCount { name: "1-5".to_string(), count: b1_5 },
        BucketCount { name: "6-20".to_string(), count: b6_20 },
        BucketCount { name: "21+".to_string(), count: b21 },
    ];

    let mut week_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT DATE_FORMAT(created_at, '%x-W%v') AS wk, COUNT(1) AS cnt \
         FROM kb_document WHERE tenant_id = ",
    );
    week_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0 AND created_at >= DATE_SUB(NOW(), INTERVAL ")
        .push_bind(days)
        .push(" DAY)");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        week_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    week_qb.push(" GROUP BY wk ORDER BY wk ASC");
    let week_rows = week_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询周趋势失败: {}", e)))?;

    let weekly_trends = week_rows
        .into_iter()
        .map(|r| PeriodTrend {
            period: r.get("wk"),
            doc_count: r.get("cnt"),
        })
        .collect();

    Ok(Json(ApiResponse::ok(ContentDistributionVO {
        file_types,
        approval_statuses,
        sync_statuses,
        chunk_density,
        weekly_trends,
    })))
}

async fn group_doc_column(
    state: &KbState,
    tenant_id: i64,
    kb_id: Option<i64>,
    col: &str,
) -> Result<Vec<BucketCount>, GatewayError> {
    let sql = format!(
        "SELECT COALESCE({}, 'UNKNOWN') AS k, COUNT(1) AS cnt FROM kb_document WHERE tenant_id = ",
        col
    );
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(sql);
    qb.push_bind(tenant_id).push(" AND deleted = 0");
    if let Some(id) = kb_id.filter(|&v| v > 0) {
        qb.push(" AND kb_id = ").push_bind(id);
    }
    qb.push(" GROUP BY k ORDER BY cnt DESC");

    let rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("聚合 {} 失败: {}", col, e)))?;

    Ok(rows
        .into_iter()
        .map(|r| BucketCount {
            name: r.get("k"),
            count: r.get("cnt"),
        })
        .collect())
}

async fn topic_graph_get(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(req): Query<InsightsReq>,
) -> Result<Json<ApiResponse<TopicGraphVO>>, GatewayError> {
    topic_graph_impl(&state, &headers, req).await
}

async fn topic_graph_post(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    body: Option<Json<InsightsReq>>,
) -> Result<Json<ApiResponse<TopicGraphVO>>, GatewayError> {
    topic_graph_impl(&state, &headers, body.map(|b| b.0).unwrap_or_default()).await
}

async fn topic_graph_impl(
    state: &KbState,
    headers: &HeaderMap,
    req: InsightsReq,
) -> Result<Json<ApiResponse<TopicGraphVO>>, GatewayError> {
    let caller = extract_kb_caller(headers, &state.internal_auth, state.config.default_tenant_id)?;
    let max_nodes = req.max_nodes.unwrap_or(60).clamp(10, 80);

    let mut nodes: Vec<GraphNode> = Vec::new();
    let mut links: Vec<GraphLink> = Vec::new();
    let mut truncated = false;

    let mut base_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id, name FROM kb_base WHERE tenant_id = ");
    base_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        base_qb.push(" AND id = ").push_bind(kb_id);
    }
    base_qb.push(" LIMIT 15");
    let bases = base_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询主题图空间失败: {}", e)))?;

    for b in bases {
        if nodes.len() >= max_nodes {
            truncated = true;
            break;
        }
        let kb_id: i64 = b.get("id");
        nodes.push(GraphNode {
            id: format!("kb:{}", kb_id),
            label: b.get("name"),
            category: "SPACE".to_string(),
            value: 30.0,
            kb_id: Some(kb_id),
            ref_id: Some(kb_id),
        });
    }

    let mut cat_qb: QueryBuilder<MySql> =
        QueryBuilder::new("SELECT id, kb_id, name FROM kb_category WHERE tenant_id = ");
    cat_qb.push_bind(caller.tenant_id).push(" AND deleted = 0");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        cat_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    cat_qb.push(" LIMIT 40");
    let cats = cat_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询主题图分类失败: {}", e)))?;

    for c in cats {
        if nodes.len() >= max_nodes {
            truncated = true;
            break;
        }
        let cid: i64 = c.get("id");
        let kb_id: i64 = c.get("kb_id");
        let node_id = format!("cat:{}", cid);
        nodes.push(GraphNode {
            id: node_id.clone(),
            label: c.get("name"),
            category: "CATEGORY".to_string(),
            value: 18.0,
            kb_id: Some(kb_id),
            ref_id: Some(cid),
        });
        links.push(GraphLink {
            source: format!("kb:{}", kb_id),
            target: node_id,
            relation: "CONTAINS".to_string(),
            weight: 1.0,
        });
    }

    let mut wiki_qb: QueryBuilder<MySql> = QueryBuilder::new(
        "SELECT id, kb_id, category_id, title FROM kb_wiki_page WHERE tenant_id = ",
    );
    wiki_qb
        .push_bind(caller.tenant_id)
        .push(" AND deleted = 0 AND approval_status = 'APPROVED'");
    if let Some(kb_id) = req.kb_id.filter(|&v| v > 0) {
        wiki_qb.push(" AND kb_id = ").push_bind(kb_id);
    }
    wiki_qb.push(" ORDER BY updated_at DESC LIMIT 40");
    let wikis = wiki_qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询主题图 Wiki 失败: {}", e)))?;

    for w in wikis {
        if nodes.len() >= max_nodes {
            truncated = true;
            break;
        }
        let wid: i64 = w.get("id");
        let kb_id: i64 = w.get("kb_id");
        let cat_id: Option<i64> = w.try_get("category_id").ok().flatten();
        let node_id = format!("wiki:{}", wid);
        nodes.push(GraphNode {
            id: node_id.clone(),
            label: w.get("title"),
            category: "WIKI".to_string(),
            value: 12.0,
            kb_id: Some(kb_id),
            ref_id: Some(wid),
        });
        let parent = cat_id
            .map(|c| format!("cat:{}", c))
            .unwrap_or_else(|| format!("kb:{}", kb_id));
        links.push(GraphLink {
            source: parent,
            target: node_id,
            relation: "TOPIC".to_string(),
            weight: 0.8,
        });
    }

    Ok(Json(ApiResponse::ok(TopicGraphVO {
        truncated,
        nodes,
        links,
    })))
}

async fn count_with_optional_kb(
    state: &KbState,
    prefix: &str,
    suffix: &str,
    tenant_id: i64,
    kb_id: Option<i64>,
) -> Result<i64, GatewayError> {
    let mut qb: QueryBuilder<MySql> = QueryBuilder::new(prefix);
    qb.push_bind(tenant_id).push(suffix);
    if let Some(id) = kb_id.filter(|&v| v > 0) {
        qb.push(" AND kb_id = ").push_bind(id);
    }
    qb.build_query_scalar()
        .fetch_one(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("统计查询失败: {}", e)))
}
