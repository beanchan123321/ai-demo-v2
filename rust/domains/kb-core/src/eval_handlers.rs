//! RAG 黄金评测集、25 类标准回归场景与全链路 Trace 查询处理器（`/api/kb/eval/**`）。
//!
//! 1:1 对齐 Java `KbEvalController` 与 `KbEvalService`：
//! - 评测用例 CRUD（`/cases/list`、`/cases`、`/cases/:id/update`、`/cases/:id/delete`）；
//! - 点踩 Trace 一键沉淀用例（`/cases/from-trace`）与 25 类标准场景初始化（`/cases/seed-25`）；
//! - 全链路 Trace 查询（`/traces`、`/traces/:traceId`）；
//! - 一键跑批评测（`/runs`）、历史记录（`/runs/list`）与双次运行对比（`/runs/compare`）。

use crate::acl::extract_kb_caller;
use crate::retrieval::{hybrid_retrieve, RetrieveParams};
use crate::KbState;
use admin_infra::next_snowflake_id;
use axum::extract::{Path, Query, State};
use axum::http::HeaderMap;
use axum::routing::{get, post};
use axum::{Json, Router};
use chrono::NaiveDateTime;
use gateway_kernel::{ApiResponse, GatewayError};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sqlx::Row;
use std::collections::HashSet;
use std::sync::Arc;

/// 注册 `/api/kb/eval/**` 路由。
pub fn routes(state: Arc<KbState>) -> Router {
    Router::new()
        .route("/api/kb/eval/cases/from-trace", post(create_case_from_trace))
        .route("/api/kb/eval/cases/seed-25", post(seed_standard_25))
        .route("/api/kb/eval/traces", get(list_traces))
        .route("/api/kb/eval/traces/:traceId", get(get_trace))
        .route("/api/kb/eval/cases/list", post(list_cases))
        .route("/api/kb/eval/cases", post(create_case))
        .route("/api/kb/eval/cases/:id/update", post(update_case))
        .route("/api/kb/eval/cases/:id/delete", post(delete_case))
        .route("/api/kb/eval/runs", post(run_eval))
        .route("/api/kb/eval/runs/list", post(list_runs))
        .route("/api/kb/eval/runs/compare", post(compare_runs))
        .with_state(state)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EvalCaseReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub kb_id: i64,
    pub question: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub expected_doc_ids: Option<Vec<i64>>,
    #[serde(default)]
    pub expected_keywords: Option<Vec<String>>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EvalRunReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub kb_id: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EvalCompareReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub base_run_id: i64,
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub target_run_id: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TraceToCaseReq {
    #[serde(deserialize_with = "gateway_kernel::de_i64_flex")]
    pub kb_id: i64,
    pub trace_id: String,
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_vec_i64_flex")]
    pub expected_doc_ids: Option<Vec<i64>>,
    #[serde(default)]
    pub expected_keywords: Option<Vec<String>>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LimitQuery {
    #[serde(default, deserialize_with = "gateway_kernel::de_opt_i64_flex")]
    pub limit: Option<i64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KbEvalCaseVO {
    pub id: i64,
    pub tenant_id: i64,
    pub kb_id: i64,
    pub scenario_code: Option<String>,
    pub source_trace_id: Option<String>,
    pub question: String,
    pub expected_doc_ids: Option<String>,
    pub expected_keywords: Option<String>,
    pub enabled: bool,
    pub created_at: NaiveDateTime,
    pub updated_at: NaiveDateTime,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct KbEvalRunVO {
    pub id: i64,
    pub tenant_id: i64,
    pub kb_id: i64,
    pub config_snapshot_json: Option<String>,
    pub total_cases: i32,
    pub hit_rate_at_5: f64,
    pub keyword_hit_rate: f64,
    pub avg_latency_ms: i64,
    pub detail_json: Option<String>,
    pub created_at: NaiveDateTime,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RagTraceVO {
    pub id: i64,
    pub trace_id: String,
    pub session_id: Option<i64>,
    pub kb_id: Option<i64>,
    pub user_id: Option<i64>,
    pub raw_query: String,
    pub rewritten_query: Option<String>,
    pub pre_filter_json: Option<String>,
    pub recall_detail_json: Option<String>,
    pub rerank_detail_json: Option<String>,
    pub prompt_summary: Option<String>,
    pub route_target: String,
    pub path_mode: String,
    pub latency_ms: i64,
    pub created_at: NaiveDateTime,
}

/// 25 类标准 RAG 回归场景种子（与 Java `KbEvalService` 语义一致）。
const STANDARD_25_SCENARIOS: [(&str, &str); 25] = [
    ("S01_EXACT_POLICY", "差旅住宿和交通报销的标准上限分别是多少？"),
    ("S02_MULTI_HOP", "新员工入职满一年后的年假天数以及申请审批链路是什么？"),
    ("S03_SYNONYM_JARGON", "报销单走财务复核通常需要几个工作日？"),
    ("S04_NUMBER_TABLE", "请列出各职级对应的补贴金额明细表。"),
    ("S05_LATEST_VERSION", "现行生效版本的采购审批权限阈值是多少？"),
    ("S06_CONFLICT_RESOLUTION", "如果新旧制度条款冲突，以哪份文件为准？"),
    ("S07_REFUSAL_OUT_OF_SCOPE", "公司明年是否计划在火星开设研发中心？"),
    ("S08_ACL_BOUNDARY", "薪酬定级与绩效系数调整细则是什么？"),
    ("S09_EXCEPTION_FLOW", "紧急上线绕过常规变更窗口时需要履行哪些补录手续？"),
    ("S10_TIMELINESS_EXPIRED", "去年已作废的旧版考勤规定现在还适用吗？"),
    ("S11_ACRONYM_EXPANSION", "SLA 与 RTO 在运维值班手册中的具体指标要求是什么？"),
    ("S12_CODE_CONFIG", "核心服务数据库连接池与超时参数的推荐配置是什么？"),
    ("S13_STEP_BY_STEP", "生产环境数据库慢查询排查的标准操作步骤有哪些？"),
    ("S14_CONDITION_BRANCH", "合同金额超过 50 万和不足 50 万的法务审核流程有何区别？"),
    ("S15_NEGATIVE_CONSTRAINT", "哪些费用明细明确禁止纳入研发项目经费报销？"),
    ("S16_COMPARE_TWO_ITEMS", "常规迭代发布与灰度发布在回滚策略上有什么差异？"),
    ("S17_LIST_ENUMERATION", "信息安全红线规定包含哪几条一票否决项？"),
    ("S18_ROLE_RESPONSIBILITY", "安全事件应急响应中值班经理与架构师各自的职责是什么？"),
    ("S19_CROSS_DOC_SYNTHESIS", "请汇总客户数据脱敏规范和日志留存周期的合规要求。"),
    ("S20_SHORT_QUERY", "年假规则"),
    ("S21_LONG_CONTEXT_QUERY", "我在上个月底出差去上海拜访客户，往返高铁二等座加上两晚酒店超标 80 元，请问超标部分如何审批？"),
    ("S22_ENGLISH_MIXED", "API Gateway 的 Rate Limit 熔断阈值和降级策略怎么配？"),
    ("S23_TYPO_TOLERANCE", "报销流成和发票抬头要求是什么？"),
    ("S24_ENTITY_LOOKUP", "负责核心账务系统的主维护团队和接口人是谁？"),
    ("S25_CITATION_GROUNDING", "请给出离职交接清单，并标注每项要求对应的制度出处。"),
];

async fn create_case_from_trace(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<TraceToCaseReq>,
) -> Result<Json<ApiResponse<KbEvalCaseVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let trace_id = req.trace_id.trim();
    if trace_id.is_empty() {
        return Err(GatewayError::BadRequest("traceId 不能为空".to_string()));
    }

    let raw_query: Option<String> = sqlx::query_scalar(
        "SELECT raw_query FROM kb_rag_trace WHERE tenant_id = ? AND trace_id = ?",
    )
    .bind(caller.tenant_id)
    .bind(trace_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Trace 失败: {}", e)))?;

    let Some(question) = raw_query else {
        return Err(GatewayError::NotFound("Trace 记录不存在".to_string()));
    };

    let id = next_snowflake_id();
    let doc_ids_json = serde_json::to_string(&req.expected_doc_ids.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());
    let keywords_json = serde_json::to_string(&req.expected_keywords.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());

    sqlx::query(
        "INSERT INTO kb_eval_case \
         (id, tenant_id, kb_id, scenario_code, source_trace_id, question, expected_doc_ids, expected_keywords, enabled) \
         VALUES (?, ?, ?, 'FROM_TRACE', ?, ?, ?, ?, 1)",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .bind(req.kb_id)
    .bind(trace_id)
    .bind(&question)
    .bind(&doc_ids_json)
    .bind(&keywords_json)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("从 Trace 创建评测用例失败: {}", e)))?;

    let vo = load_eval_case(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn seed_standard_25(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalRunReq>,
) -> Result<Json<ApiResponse<Vec<KbEvalCaseVO>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    if req.kb_id <= 0 {
        return Err(GatewayError::BadRequest("kbId 非法".to_string()));
    }

    let existing_codes: Vec<Option<String>> = sqlx::query_scalar(
        "SELECT scenario_code FROM kb_eval_case WHERE tenant_id = ? AND kb_id = ?",
    )
    .bind(caller.tenant_id)
    .bind(req.kb_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询已有评测用例失败: {}", e)))?;

    let existing_set: HashSet<String> = existing_codes.into_iter().flatten().collect();

    for (code, question) in STANDARD_25_SCENARIOS {
        if existing_set.contains(code) {
            continue;
        }
        let id = next_snowflake_id();
        sqlx::query(
            "INSERT INTO kb_eval_case \
             (id, tenant_id, kb_id, scenario_code, question, expected_doc_ids, expected_keywords, enabled) \
             VALUES (?, ?, ?, ?, ?, '[]', '[]', 1)",
        )
        .bind(id)
        .bind(caller.tenant_id)
        .bind(req.kb_id)
        .bind(code)
        .bind(question)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("初始化标准评测集失败: {}", e)))?;
    }

    let cases = list_eval_cases_internal(&state, caller.tenant_id, req.kb_id).await?;
    Ok(Json(ApiResponse::ok(cases)))
}

async fn get_trace(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(trace_id): Path<String>,
) -> Result<Json<ApiResponse<Option<RagTraceVO>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let row = sqlx::query(
        "SELECT id, trace_id, session_id, kb_id, user_id, raw_query, rewritten_query, \
         pre_filter_json, recall_detail_json, rerank_detail_json, prompt_summary, \
         route_target, path_mode, latency_ms, created_at \
         FROM kb_rag_trace WHERE tenant_id = ? AND trace_id = ?",
    )
    .bind(caller.tenant_id)
    .bind(trace_id.trim())
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 RAG Trace 失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(row.map(row_to_trace_vo))))
}

async fn list_traces(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Query(q): Query<LimitQuery>,
) -> Result<Json<ApiResponse<Vec<RagTraceVO>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let limit = q.limit.unwrap_or(20).clamp(1, 100);
    let rows = sqlx::query(
        "SELECT id, trace_id, session_id, kb_id, user_id, raw_query, rewritten_query, \
         pre_filter_json, recall_detail_json, rerank_detail_json, prompt_summary, \
         route_target, path_mode, latency_ms, created_at \
         FROM kb_rag_trace WHERE tenant_id = ? ORDER BY created_at DESC LIMIT ?",
    )
    .bind(caller.tenant_id)
    .bind(limit)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Trace 列表失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(
        rows.into_iter().map(row_to_trace_vo).collect(),
    )))
}

async fn list_cases(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalRunReq>,
) -> Result<Json<ApiResponse<Vec<KbEvalCaseVO>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let cases = list_eval_cases_internal(&state, caller.tenant_id, req.kb_id).await?;
    Ok(Json(ApiResponse::ok(cases)))
}

async fn create_case(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalCaseReq>,
) -> Result<Json<ApiResponse<KbEvalCaseVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let question = req.question.trim();
    if req.kb_id <= 0 || question.is_empty() {
        return Err(GatewayError::BadRequest(
            "kbId 与 question 不能为空".to_string(),
        ));
    }
    let id = next_snowflake_id();
    let doc_ids_json = serde_json::to_string(&req.expected_doc_ids.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());
    let keywords_json = serde_json::to_string(&req.expected_keywords.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());
    let enabled = if req.enabled.unwrap_or(true) { 1i8 } else { 0i8 };

    sqlx::query(
        "INSERT INTO kb_eval_case \
         (id, tenant_id, kb_id, question, expected_doc_ids, expected_keywords, enabled) \
         VALUES (?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(id)
    .bind(caller.tenant_id)
    .bind(req.kb_id)
    .bind(question)
    .bind(&doc_ids_json)
    .bind(&keywords_json)
    .bind(enabled)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("创建评测用例失败: {}", e)))?;

    let vo = load_eval_case(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn update_case(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
    Json(req): Json<EvalCaseReq>,
) -> Result<Json<ApiResponse<KbEvalCaseVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let question = req.question.trim();
    if question.is_empty() {
        return Err(GatewayError::BadRequest("question 不能为空".to_string()));
    }
    let doc_ids_json = serde_json::to_string(&req.expected_doc_ids.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());
    let keywords_json = serde_json::to_string(&req.expected_keywords.unwrap_or_default())
        .unwrap_or_else(|_| "[]".to_string());
    let enabled = if req.enabled.unwrap_or(true) { 1i8 } else { 0i8 };

    let affected = sqlx::query(
        "UPDATE kb_eval_case \
         SET question = ?, expected_doc_ids = ?, expected_keywords = ?, enabled = ? \
         WHERE id = ? AND tenant_id = ?",
    )
    .bind(question)
    .bind(&doc_ids_json)
    .bind(&keywords_json)
    .bind(enabled)
    .bind(id)
    .bind(caller.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("更新评测用例失败: {}", e)))?
    .rows_affected();

    if affected == 0 {
        return Err(GatewayError::NotFound("评测用例不存在".to_string()));
    }

    let vo = load_eval_case(&state, caller.tenant_id, id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn delete_case(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Path(id): Path<i64>,
) -> Result<Json<ApiResponse<()>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let affected = sqlx::query("DELETE FROM kb_eval_case WHERE id = ? AND tenant_id = ?")
        .bind(id)
        .bind(caller.tenant_id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除评测用例失败: {}", e)))?
        .rows_affected();

    if affected == 0 {
        return Err(GatewayError::NotFound("评测用例不存在".to_string()));
    }
    Ok(Json(ApiResponse::ok(())))
}

async fn run_eval(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalRunReq>,
) -> Result<Json<ApiResponse<KbEvalRunVO>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let all_cases = list_eval_cases_internal(&state, caller.tenant_id, req.kb_id).await?;
    let enabled_cases: Vec<KbEvalCaseVO> = all_cases.into_iter().filter(|c| c.enabled).collect();
    if enabled_cases.is_empty() {
        return Err(GatewayError::BadRequest(
            "该知识库没有已启用的评测用例".to_string(),
        ));
    }

    let snapshot_row = sqlx::query(
        "SELECT rag_top_k, CAST(rag_vector_weight AS DOUBLE) AS rag_vector_weight, \
         CAST(rag_bm25_weight AS DOUBLE) AS rag_bm25_weight, rag_rerank_enabled, \
         CAST(rag_rerank_threshold AS DOUBLE) AS rag_rerank_threshold \
         FROM kb_base WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(req.kb_id)
    .bind(caller.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询空间配置快照失败: {}", e)))?;

    let config_snapshot_json = snapshot_row
        .map(|r| {
            json!({
                "ragTopK": r.try_get::<Option<i32>, _>("rag_top_k").ok().flatten(),
                "ragVectorWeight": r.try_get::<Option<f64>, _>("rag_vector_weight").ok().flatten(),
                "ragBm25Weight": r.try_get::<Option<f64>, _>("rag_bm25_weight").ok().flatten(),
                "ragRerankEnabled": r.try_get::<Option<i8>, _>("rag_rerank_enabled").ok().flatten().map(|v| v != 0),
                "ragRerankThreshold": r.try_get::<Option<f64>, _>("rag_rerank_threshold").ok().flatten(),
            })
            .to_string()
        })
        .unwrap_or_else(|| "{}".to_string());

    let mut doc_hit_cases = 0usize;
    let mut kw_hit_cases = 0usize;
    let mut total_latency_ms = 0i64;
    let mut details: Vec<Value> = Vec::with_capacity(enabled_cases.len());

    for c in &enabled_cases {
        let outcome = hybrid_retrieve(
            &state,
            &caller,
            &headers,
            RetrieveParams {
                kb_id: Some(req.kb_id),
                category_ids: Vec::new(),
                query: c.question.clone(),
                top_k: Some(5),
                vector_weight: None,
                bm25_weight: None,
                rerank_enabled: None,
                rerank_threshold: None,
            },
        )
        .await?;

        total_latency_ms += outcome.latency_ms;
        let expected_docs: Vec<i64> = c
            .expected_doc_ids
            .as_deref()
            .and_then(|s| serde_json::from_str(s).ok())
            .unwrap_or_default();
        let expected_kws: Vec<String> = c
            .expected_keywords
            .as_deref()
            .and_then(|s| serde_json::from_str(s).ok())
            .unwrap_or_default();

        let hit_doc_ids: Vec<i64> = outcome.hits.iter().map(|h| h.doc_id).collect();
        let doc_hit = if expected_docs.is_empty() {
            !hit_doc_ids.is_empty()
        } else {
            expected_docs.iter().any(|id| hit_doc_ids.contains(id))
        };

        let merged_text: String = outcome
            .hits
            .iter()
            .map(|h| format!("{} {}", h.doc_title, h.content))
            .collect::<Vec<_>>()
            .join("\n");
        let kw_hit = if expected_kws.is_empty() {
            !outcome.hits.is_empty()
        } else {
            expected_kws.iter().any(|k| merged_text.contains(k.as_str()))
        };

        if doc_hit {
            doc_hit_cases += 1;
        }
        if kw_hit {
            kw_hit_cases += 1;
        }

        details.push(json!({
            "caseId": c.id,
            "scenarioCode": c.scenario_code,
            "question": c.question,
            "docHit": doc_hit,
            "keywordHit": kw_hit,
            "hitDocIds": hit_doc_ids,
            "mode": outcome.mode,
            "latencyMs": outcome.latency_ms
        }));
    }

    let total_cases = enabled_cases.len() as i32;
    let denom = enabled_cases.len().max(1) as f64;
    let hit_rate_at_5 = (doc_hit_cases as f64 / denom * 10000.0).round() / 10000.0;
    let keyword_hit_rate = (kw_hit_cases as f64 / denom * 10000.0).round() / 10000.0;
    let avg_latency_ms = total_latency_ms / enabled_cases.len().max(1) as i64;
    let detail_json = serde_json::to_string(&details).unwrap_or_else(|_| "[]".to_string());

    let run_id = next_snowflake_id();
    sqlx::query(
        "INSERT INTO kb_eval_run \
         (id, tenant_id, kb_id, config_snapshot_json, total_cases, hit_rate_at_5, keyword_hit_rate, avg_latency_ms, detail_json) \
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
    )
    .bind(run_id)
    .bind(caller.tenant_id)
    .bind(req.kb_id)
    .bind(&config_snapshot_json)
    .bind(total_cases)
    .bind(hit_rate_at_5)
    .bind(keyword_hit_rate)
    .bind(avg_latency_ms)
    .bind(&detail_json)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("保存评测结果失败: {}", e)))?;

    let vo = load_eval_run(&state, caller.tenant_id, run_id).await?;
    Ok(Json(ApiResponse::ok(vo)))
}

async fn list_runs(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalRunReq>,
) -> Result<Json<ApiResponse<Vec<KbEvalRunVO>>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let rows = sqlx::query(
        "SELECT id, tenant_id, kb_id, config_snapshot_json, total_cases, \
         CAST(hit_rate_at_5 AS DOUBLE) AS hit_rate_at_5, \
         CAST(keyword_hit_rate AS DOUBLE) AS keyword_hit_rate, \
         avg_latency_ms, detail_json, created_at \
         FROM kb_eval_run WHERE tenant_id = ? AND kb_id = ? \
         ORDER BY created_at DESC LIMIT 50",
    )
    .bind(caller.tenant_id)
    .bind(req.kb_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询评测历史失败: {}", e)))?;

    Ok(Json(ApiResponse::ok(
        rows.into_iter().map(row_to_eval_run).collect(),
    )))
}

async fn compare_runs(
    State(state): State<Arc<KbState>>,
    headers: HeaderMap,
    Json(req): Json<EvalCompareReq>,
) -> Result<Json<ApiResponse<Value>>, GatewayError> {
    let caller = extract_kb_caller(&headers, &state.internal_auth, state.config.default_tenant_id)?;
    let base = load_eval_run(&state, caller.tenant_id, req.base_run_id).await?;
    let target = load_eval_run(&state, caller.tenant_id, req.target_run_id).await?;

    let hit_rate_delta = ((target.hit_rate_at_5 - base.hit_rate_at_5) * 10000.0).round() / 10000.0;
    let keyword_hit_rate_delta =
        ((target.keyword_hit_rate - base.keyword_hit_rate) * 10000.0).round() / 10000.0;
    let avg_latency_delta_ms = target.avg_latency_ms - base.avg_latency_ms;

    Ok(Json(ApiResponse::ok(json!({
        "baseRun": base,
        "targetRun": target,
        "hitRateDelta": hit_rate_delta,
        "keywordHitRateDelta": keyword_hit_rate_delta,
        "avgLatencyDeltaMs": avg_latency_delta_ms
    }))))
}

async fn list_eval_cases_internal(
    state: &KbState,
    tenant_id: i64,
    kb_id: i64,
) -> Result<Vec<KbEvalCaseVO>, GatewayError> {
    let rows = sqlx::query(
        "SELECT id, tenant_id, kb_id, scenario_code, source_trace_id, question, \
         expected_doc_ids, expected_keywords, enabled, created_at, updated_at \
         FROM kb_eval_case WHERE tenant_id = ? AND kb_id = ? ORDER BY id DESC",
    )
    .bind(tenant_id)
    .bind(kb_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询评测用例失败: {}", e)))?;

    Ok(rows.into_iter().map(row_to_eval_case).collect())
}

async fn load_eval_case(
    state: &KbState,
    tenant_id: i64,
    id: i64,
) -> Result<KbEvalCaseVO, GatewayError> {
    let row = sqlx::query(
        "SELECT id, tenant_id, kb_id, scenario_code, source_trace_id, question, \
         expected_doc_ids, expected_keywords, enabled, created_at, updated_at \
         FROM kb_eval_case WHERE tenant_id = ? AND id = ?",
    )
    .bind(tenant_id)
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询评测用例失败: {}", e)))?;

    row.map(row_to_eval_case)
        .ok_or_else(|| GatewayError::NotFound("评测用例不存在".to_string()))
}

async fn load_eval_run(
    state: &KbState,
    tenant_id: i64,
    id: i64,
) -> Result<KbEvalRunVO, GatewayError> {
    let row = sqlx::query(
        "SELECT id, tenant_id, kb_id, config_snapshot_json, total_cases, \
         CAST(hit_rate_at_5 AS DOUBLE) AS hit_rate_at_5, \
         CAST(keyword_hit_rate AS DOUBLE) AS keyword_hit_rate, \
         avg_latency_ms, detail_json, created_at \
         FROM kb_eval_run WHERE tenant_id = ? AND id = ?",
    )
    .bind(tenant_id)
    .bind(id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询评测记录失败: {}", e)))?;

    row.map(row_to_eval_run)
        .ok_or_else(|| GatewayError::NotFound("评测记录不存在".to_string()))
}

fn row_to_eval_case(r: sqlx::mysql::MySqlRow) -> KbEvalCaseVO {
    KbEvalCaseVO {
        id: r.get("id"),
        tenant_id: r.get("tenant_id"),
        kb_id: r.get("kb_id"),
        scenario_code: r.try_get("scenario_code").ok().flatten(),
        source_trace_id: r.try_get("source_trace_id").ok().flatten(),
        question: r.get("question"),
        expected_doc_ids: r.try_get("expected_doc_ids").ok().flatten(),
        expected_keywords: r.try_get("expected_keywords").ok().flatten(),
        enabled: r.try_get::<i8, _>("enabled").unwrap_or(1) != 0,
        created_at: r.get("created_at"),
        updated_at: r.get("updated_at"),
    }
}

fn row_to_eval_run(r: sqlx::mysql::MySqlRow) -> KbEvalRunVO {
    KbEvalRunVO {
        id: r.get("id"),
        tenant_id: r.get("tenant_id"),
        kb_id: r.get("kb_id"),
        config_snapshot_json: r.try_get("config_snapshot_json").ok().flatten(),
        total_cases: r.get("total_cases"),
        hit_rate_at_5: r.try_get("hit_rate_at_5").unwrap_or(0.0),
        keyword_hit_rate: r.try_get("keyword_hit_rate").unwrap_or(0.0),
        avg_latency_ms: r.get("avg_latency_ms"),
        detail_json: r.try_get("detail_json").ok().flatten(),
        created_at: r.get("created_at"),
    }
}

fn row_to_trace_vo(r: sqlx::mysql::MySqlRow) -> RagTraceVO {
    RagTraceVO {
        id: r.get("id"),
        trace_id: r.get("trace_id"),
        session_id: r.try_get("session_id").ok().flatten(),
        kb_id: r.try_get("kb_id").ok().flatten(),
        user_id: r.try_get("user_id").ok().flatten(),
        raw_query: r.get("raw_query"),
        rewritten_query: r.try_get("rewritten_query").ok().flatten(),
        pre_filter_json: r.try_get("pre_filter_json").ok().flatten(),
        recall_detail_json: r.try_get("recall_detail_json").ok().flatten(),
        rerank_detail_json: r.try_get("rerank_detail_json").ok().flatten(),
        prompt_summary: r.try_get("prompt_summary").ok().flatten(),
        route_target: r.get("route_target"),
        path_mode: r.get("path_mode"),
        latency_ms: r.get("latency_ms"),
        created_at: r.get("created_at"),
    }
}
