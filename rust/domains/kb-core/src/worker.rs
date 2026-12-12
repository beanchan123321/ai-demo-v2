//! 快慢双通道后台异步入库与 Wiki 自动合成 Worker（Tokio 原生实现）。
//!
//! 对齐 Java `KbIngestionOrchestrator` + `KbSyncCompensationJob` + `WikiSynthesizerService`：
//! - **FAST_INDEX 通道**（3 秒轮询）：
//!   - `DOC_INGEST`：读取文档（若尚未切片则调用 `parser` + `cleaning` + `split_markdown_chunks` 自动入库 `kb_chunk`），
//!     批量调用 `AiGatewayClient::embed` 并双写 `MilvusClient::upsert_chunks` + `EsClient::bulk_upsert_chunks`，
//!     成功后回写 `kb_document.sync_status = 'SYNCED'`；
//!   - `DOC_CLEANUP`：清理 Milvus 与 ES 中的文档切片索引；
//! - **SLOW_SEMANTIC 通道**（8 秒轮询）：
//!   - `WIKI_REBUILD`：拉取词条溯源文档切片，调用 `AiGatewayClient::chat_complete` 合成结构化 Markdown 百科；
//!     若词条处于 `HUMAN_LOCKED` 锁定态，严格写入 `draft_summary` + `need_review = 1` 不覆盖人工正文；
//! - **租约抢占与指数退避重试**：基于 V18 `lease_expire_at` / `locked_by` 防多实例重复消费，失败 5 次自动转 `DEAD`。

use crate::cleaning::{clean_document_text, is_quality_chunk};
use crate::clients::{ChunkIndexRecord, WikiIndexRecord};
use crate::document_handlers::{compute_simhash64, split_markdown_chunks};
use crate::parser::parse_document_bytes;
use crate::KbState;
use admin_infra::next_snowflake_id;
use gateway_kernel::GatewayError;
use sqlx::Row;
use std::sync::Arc;
use std::time::Duration;
use tracing::{error, info, warn};
use uuid::Uuid;

const MAX_RETRIES: i32 = 5;

#[derive(Debug, Clone)]
struct AsyncTaskRow {
    id: i64,
    tenant_id: i64,
    doc_id: i64,
    wiki_page_id: i64,
    lane: String,
    task_type: String,
    retry_count: i32,
}

/// 启动快慢双通道后台 Worker（支持 `tokio::sync::watch` 优雅停机，避免中途强杀在途任务）。
pub fn spawn_dual_lane_workers(
    state: Arc<KbState>,
    shutdown_rx: tokio::sync::watch::Receiver<bool>,
) {
    let instance_id = format!("kb-rust-{}", &Uuid::new_v4().simple().to_string()[..8]);
    info!(%instance_id, "spawning Rust dual-lane async ingestion & wiki workers");

    let fast_state = state.clone();
    let fast_id = instance_id.clone();
    let mut fast_rx = shutdown_rx.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(3));
        loop {
            tokio::select! {
                _ = fast_rx.changed() => {
                    if *fast_rx.borrow() {
                        info!("FAST_INDEX worker stopped gracefully");
                        break;
                    }
                }
                _ = interval.tick() => {
                    if let Err(e) = poll_and_run_lane(&fast_state, "FAST_INDEX", &fast_id).await {
                        warn!(error = %e, "FAST_INDEX worker poll error");
                    }
                }
            }
        }
    });

    let slow_state = state;
    let slow_id = instance_id;
    let mut slow_rx = shutdown_rx;
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(8));
        loop {
            tokio::select! {
                _ = slow_rx.changed() => {
                    if *slow_rx.borrow() {
                        info!("SLOW_SEMANTIC worker stopped gracefully");
                        break;
                    }
                }
                _ = interval.tick() => {
                    if let Err(e) = poll_and_run_lane(&slow_state, "SLOW_SEMANTIC", &slow_id).await {
                        warn!(error = %e, "SLOW_SEMANTIC worker poll error");
                    }
                }
            }
        }
    });
}

async fn poll_and_run_lane(
    state: &KbState,
    lane: &str,
    instance_id: &str,
) -> Result<(), GatewayError> {
    let candidates = sqlx::query(
        "SELECT id, tenant_id, doc_id, wiki_page_id, task_type, retry_count \
         FROM kb_async_task \
         WHERE lane = ? \
           AND ( \
             (status = 'PENDING' AND (next_retry_at IS NULL OR next_retry_at <= NOW(3))) \
             OR (status = 'RUNNING' AND lease_expire_at IS NOT NULL AND lease_expire_at < NOW(3)) \
           ) \
         ORDER BY id ASC LIMIT 5",
    )
    .bind(lane)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("轮询异步任务失败: {}", e)))?;

    for row in candidates {
        let task = AsyncTaskRow {
            id: row.get("id"),
            tenant_id: row.get("tenant_id"),
            doc_id: row.get("doc_id"),
            wiki_page_id: row.get("wiki_page_id"),
            lane: lane.to_string(),
            task_type: row.get("task_type"),
            retry_count: row.get("retry_count"),
        };

        // 原子租约抢占（120 秒租约）
        let claimed = sqlx::query(
            "UPDATE kb_async_task \
             SET status = 'RUNNING', locked_by = ?, lease_expire_at = DATE_ADD(NOW(3), INTERVAL 120 SECOND) \
             WHERE id = ? AND (status = 'PENDING' OR (status = 'RUNNING' AND lease_expire_at < NOW(3)))",
        )
        .bind(instance_id)
        .bind(task.id)
        .execute(&state.db)
        .await
        .map(|r| r.rows_affected() > 0)
        .unwrap_or(false);

        if !claimed {
            continue;
        }

        let exec_res = match (task.lane.as_str(), task.task_type.as_str()) {
            ("SLOW_SEMANTIC", "DOC_INGEST") => run_slow_semantic_doc_ingest(state, &task).await,
            (_, "DOC_INGEST") => run_doc_ingest(state, &task).await,
            (_, "DOC_CLEANUP") => run_doc_cleanup(state, &task).await,
            (_, "WIKI_REBUILD") => run_wiki_rebuild(state, &task).await,
            (_, other) => {
                warn!(task_id = task.id, task_type = other, "unknown async task type, skipping");
                Ok(())
            }
        };

        match exec_res {
            Ok(()) => {
                let _ = sqlx::query(
                    "UPDATE kb_async_task \
                     SET status = 'SUCCEEDED', lease_expire_at = NULL, error_msg = NULL \
                     WHERE id = ?",
                )
                .bind(task.id)
                .execute(&state.db)
                .await;
            }
            Err(e) => {
                let next_retry = task.retry_count + 1;
                let err_msg: String = e.to_string().chars().take(900).collect();
                if next_retry >= MAX_RETRIES {
                    error!(task_id = task.id, error = %err_msg, "async task reached max retries, marking DEAD");
                    let _ = sqlx::query(
                        "UPDATE kb_async_task \
                         SET status = 'DEAD', retry_count = ?, lease_expire_at = NULL, error_msg = ? \
                         WHERE id = ?",
                    )
                    .bind(next_retry)
                    .bind(&err_msg)
                    .bind(task.id)
                    .execute(&state.db)
                    .await;
                } else {
                    let backoff_secs = (1i64 << next_retry.min(6)) * 10;
                    warn!(task_id = task.id, retry = next_retry, backoff_secs, error = %err_msg, "async task failed, scheduling retry");
                    let _ = sqlx::query(
                        "UPDATE kb_async_task \
                         SET status = 'PENDING', retry_count = ?, lease_expire_at = NULL, \
                             next_retry_at = DATE_ADD(NOW(3), INTERVAL ? SECOND), error_msg = ? \
                         WHERE id = ?",
                    )
                    .bind(next_retry)
                    .bind(backoff_secs)
                    .bind(&err_msg)
                    .bind(task.id)
                    .execute(&state.db)
                    .await;
                }
            }
        }
    }

    Ok(())
}

/// 快通道 `DOC_INGEST`：解析/清洗/切片（如缺失）-> Embedding -> 双写 Milvus & ES -> 回写 `SYNCED`。
async fn run_doc_ingest(state: &KbState, task: &AsyncTaskRow) -> Result<(), GatewayError> {
    let doc_row = sqlx::query(
        "SELECT id, kb_id, title, file_url, file_type, biz_entity, simhash, doc_status, doc_version \
         FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(task.doc_id)
    .bind(task.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("读取文档失败: {}", e)))?;

    let Some(doc) = doc_row else {
        return Ok(());
    };
    let kb_id: i64 = doc.get("kb_id");
    let title: String = doc.get("title");
    let file_url: Option<String> = doc.try_get("file_url").ok().flatten();
    let file_type: Option<String> = doc.try_get("file_type").ok().flatten();
    let biz_entity: Option<String> = doc.try_get("biz_entity").ok().flatten();
    let existing_simhash: Option<i64> = doc.try_get("simhash").ok().flatten();
    let doc_version: i32 = doc.try_get("doc_version").unwrap_or(1);
    let doc_status: String = doc
        .try_get::<Option<String>, _>("doc_status")
        .ok()
        .flatten()
        .unwrap_or_else(|| "ACTIVE".to_string());

    // 1. 若尚无分块且存在本地文件，自动解析 + 6步清洗 + Markdown 切片并在单事务内原子写入 kb_chunk
    let mut chunk_rows = sqlx::query(
        "SELECT id, content, window_content, section_path FROM kb_chunk \
         WHERE tenant_id = ? AND doc_id = ? AND deleted = 0 ORDER BY id ASC",
    )
    .bind(task.tenant_id)
    .bind(task.doc_id)
    .fetch_all(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("读取切片失败: {}", e)))?;

    if chunk_rows.is_empty() {
        if let Some(path) = file_url.as_deref().filter(|p| !p.trim().is_empty()) {
            if let Ok(bytes) = tokio::fs::read(path).await {
                let parse_filename = file_type
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(|ext| format!("doc.{}", ext.trim_start_matches('.')))
                    .unwrap_or_else(|| title.clone());
                let parsed = parse_document_bytes(
                    &state.http,
                    state.config.external_parser_url.as_deref(),
                    &parse_filename,
                    &bytes,
                )
                .await?;
                let (cleaned, _density) = clean_document_text(&parsed.raw_text);
                let pieces = split_markdown_chunks(
                    &cleaned,
                    state.config.retrieval.chunk_size,
                    state.config.retrieval.chunk_overlap,
                    state.config.retrieval.window_expand_size,
                );
                let mut tx = state
                    .db
                    .begin()
                    .await
                    .map_err(|e| GatewayError::Internal(format!("开启切片事务失败: {}", e)))?;
                let mut page_no = 1i32;
                for p in pieces {
                    if !is_quality_chunk(&p.content) {
                        continue;
                    }
                    let cid = next_snowflake_id();
                    sqlx::query(
                        "INSERT INTO kb_chunk \
                         (id, tenant_id, doc_id, content, window_content, window_start, window_end, \
                          page_no, section_path, doc_version, doc_status, sync_status, deleted, \
                          created_at, updated_at) \
                         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'NONE', 0, NOW(3), NOW(3))",
                    )
                    .bind(cid)
                    .bind(task.tenant_id)
                    .bind(task.doc_id)
                    .bind(&p.content)
                    .bind(&p.window_content)
                    .bind(p.window_start)
                    .bind(p.window_end)
                    .bind(page_no)
                    .bind(p.section_path.as_deref())
                    .bind(doc_version)
                    .bind(&doc_status)
                    .execute(&mut *tx)
                    .await
                    .map_err(|e| GatewayError::Internal(format!("写入切片失败: {}", e)))?;
                    page_no += 1;
                }
                tx.commit()
                    .await
                    .map_err(|e| GatewayError::Internal(format!("提交切片事务失败: {}", e)))?;

                chunk_rows = sqlx::query(
                    "SELECT id, content, window_content, section_path FROM kb_chunk \
                     WHERE tenant_id = ? AND doc_id = ? AND deleted = 0 ORDER BY id ASC",
                )
                .bind(task.tenant_id)
                .bind(task.doc_id)
                .fetch_all(&state.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("回查切片失败: {}", e)))?;
            }
        }
    }

    // 2. 组装索引记录并双写 ES & Milvus（分批 16 条 Embedding）
    let records: Vec<ChunkIndexRecord> = chunk_rows
        .into_iter()
        .map(|r| ChunkIndexRecord {
            chunk_id: r.get("id"),
            tenant_id: task.tenant_id,
            kb_id,
            doc_id: task.doc_id,
            doc_status: doc_status.clone(),
            content: r.get("content"),
            window_content: r
                .try_get::<Option<String>, _>("window_content")
                .ok()
                .flatten()
                .unwrap_or_default(),
            section_path: r.try_get("section_path").ok().flatten(),
        })
        .collect();

    if !records.is_empty() {
        // 先清理旧索引避免残留
        let _ = state.es.delete_chunks_by_doc(task.tenant_id, task.doc_id).await;
        let _ = state.milvus.delete_chunks_by_doc(task.tenant_id, task.doc_id).await;

        state.es.bulk_upsert_chunks(&records).await?;

        if state.milvus.config.enabled {
            for batch in records.chunks(16) {
                let texts: Vec<String> = batch
                    .iter()
                    .map(|c| {
                        if title.trim().is_empty() {
                            c.content.clone()
                        } else {
                            format!("{}\n{}", title, c.content)
                        }
                    })
                    .collect();
                let vecs = state.ai_gateway.embed(&texts).await?;
                state.milvus.upsert_chunks(batch, &vecs).await?;
            }
        }
    }

    // 3. 计算并持久化 simhash，淘汰同 biz_entity 的旧 ACTIVE 版本，并回写同步完成状态
    let computed_simhash = if !records.is_empty() {
        let joined = records
            .iter()
            .map(|r| r.content.as_str())
            .collect::<Vec<_>>()
            .join("\n");
        Some(compute_simhash64(&joined))
    } else {
        existing_simhash
    };

    if let Some(entity) = biz_entity.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        let old_doc_ids: Vec<i64> = sqlx::query_scalar(
            "SELECT id FROM kb_document \
             WHERE tenant_id = ? AND kb_id = ? AND biz_entity = ? AND id <> ? \
               AND doc_status = 'ACTIVE' AND deleted = 0",
        )
        .bind(task.tenant_id)
        .bind(kb_id)
        .bind(entity)
        .bind(task.doc_id)
        .fetch_all(&state.db)
        .await
        .unwrap_or_default();

        if !old_doc_ids.is_empty() {
            let _ = sqlx::query(
                "UPDATE kb_document \
                 SET doc_status = 'DEPRECATED', lifecycle_status = 'ARCHIVED', superseded_by = ?, updated_at = NOW(3) \
                 WHERE tenant_id = ? AND kb_id = ? AND biz_entity = ? AND id <> ? \
                   AND doc_status = 'ACTIVE' AND deleted = 0",
            )
            .bind(task.doc_id)
            .bind(task.tenant_id)
            .bind(kb_id)
            .bind(entity)
            .bind(task.doc_id)
            .execute(&state.db)
            .await;

            for old_id in old_doc_ids {
                let _ = sqlx::query(
                    "UPDATE kb_chunk SET doc_status = 'DEPRECATED', updated_at = NOW(3) \
                     WHERE tenant_id = ? AND doc_id = ? AND deleted = 0",
                )
                .bind(task.tenant_id)
                .bind(old_id)
                .execute(&state.db)
                .await;
                let _ = state.es.delete_chunks_by_doc(task.tenant_id, old_id).await;
                let _ = state.milvus.delete_chunks_by_doc(task.tenant_id, old_id).await;
            }
        }
    }

    let _ = sqlx::query(
        "UPDATE kb_chunk SET sync_status = 'SYNCED', updated_at = NOW(3) \
         WHERE doc_id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(task.doc_id)
    .bind(task.tenant_id)
    .execute(&state.db)
    .await;

    sqlx::query(
        "UPDATE kb_document SET sync_status = 'SYNCED', simhash = COALESCE(?, simhash), updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ?",
    )
    .bind(computed_simhash)
    .bind(task.doc_id)
    .bind(task.tenant_id)
    .execute(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("更新文档同步状态失败: {}", e)))?;

    info!(doc_id = task.doc_id, chunks = records.len(), "FAST_INDEX DOC_INGEST succeeded");
    Ok(())
}

/// 慢通道 `DOC_INGEST`：图谱三元组抽取 + Wiki 词条自动关联/重建（不重复执行快通道 Embedding/ES/Milvus 写入）。
async fn run_slow_semantic_doc_ingest(state: &KbState, task: &AsyncTaskRow) -> Result<(), GatewayError> {
    let doc_row = sqlx::query(
        "SELECT id, kb_id, category_id, title, perm_bucket_hash \
         FROM kb_document WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(task.doc_id)
    .bind(task.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("读取文档失败: {}", e)))?;

    let Some(doc) = doc_row else {
        return Ok(());
    };
    let kb_id: i64 = doc.get("kb_id");
    let category_id: Option<i64> = doc.try_get("category_id").ok().flatten();
    let title: String = doc.get("title");
    let perm_bucket_hash: String = doc
        .try_get::<Option<String>, _>("perm_bucket_hash")
        .ok()
        .flatten()
        .unwrap_or_default();

    let chunk_rows = sqlx::query(
        "SELECT content FROM kb_chunk WHERE tenant_id = ? AND doc_id = ? AND deleted = 0 ORDER BY id ASC LIMIT 8",
    )
    .bind(task.tenant_id)
    .bind(task.doc_id)
    .fetch_all(&state.db)
    .await
    .unwrap_or_default();

    let excerpt: String = chunk_rows
        .iter()
        .map(|r| r.get::<String, _>("content"))
        .collect::<Vec<_>>()
        .join("\n\n");

    // 1. Best-effort 知识图谱实体关系抽取
    if state.neo4j.config.enabled && !excerpt.trim().is_empty() {
        let sys = "你是企业知识图谱抽取器。从给定文档片段中抽取最多 8 条核心实体关系三元组，严格返回 JSON 数组：[{\"src\":\"实体A\",\"rel\":\"关系\",\"dst\":\"实体B\"}]，不要输出其他内容。";
        let usr = format!("文档标题：{}\n\n正文片段：\n{}", title, excerpt.chars().take(2400).collect::<String>());
        if let Ok(raw) = state
            .ai_gateway
            .chat_complete(Some(&state.config.ai_gateway.chat_strong_logic_code), sys, &usr, 0.1)
            .await
        {
            if let Ok(items) = serde_json::from_str::<Vec<serde_json::Value>>(raw.trim()) {
                let triples: Vec<(String, String, String)> = items
                    .into_iter()
                    .filter_map(|v| {
                        let s = v.get("src")?.as_str()?.to_string();
                        let r = v.get("rel")?.as_str()?.to_string();
                        let o = v.get("dst")?.as_str()?.to_string();
                        Some((s, r, o))
                    })
                    .collect();
                if let Err(e) = state.neo4j.upsert_entity_triples(task.tenant_id, task.doc_id, &triples).await {
                    warn!(doc_id = task.doc_id, error = %e, "SLOW_SEMANTIC graph upsert degraded");
                }
            }
        }
    }

    // 2. 关联或重建 Wiki 词条（若已存在对应词条则触发重建）
    let doc_id_json = format!("[{}]", task.doc_id);
    let existing_wiki_id: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM kb_wiki_page \
         WHERE tenant_id = ? AND kb_id = ? AND deleted = 0 \
           AND (title = ? OR JSON_CONTAINS(source_doc_ids, CAST(? AS JSON))) \
         LIMIT 1",
    )
    .bind(task.tenant_id)
    .bind(kb_id)
    .bind(&title)
    .bind(&doc_id_json)
    .fetch_optional(&state.db)
    .await
    .unwrap_or(None);

    if let Some(wiki_id) = existing_wiki_id {
        let mut rebuild_task = task.clone();
        rebuild_task.wiki_page_id = wiki_id;
        if let Err(e) = run_wiki_rebuild(state, &rebuild_task).await {
            warn!(doc_id = task.doc_id, wiki_id, error = %e, "SLOW_SEMANTIC wiki rebuild degraded");
        }
    } else if !excerpt.trim().is_empty() {
        let auto_pub: i8 = sqlx::query_scalar("SELECT auto_publish_wiki FROM kb_base WHERE id = ? AND tenant_id = ? LIMIT 1")
            .bind(kb_id)
            .bind(task.tenant_id)
            .fetch_optional(&state.db)
            .await
            .ok()
            .flatten()
            .unwrap_or(0);
        if auto_pub == 1 {
            let sys = "你是企业知识百科编辑助手。请根据文档片段提炼结构化 Markdown 词条摘要，不得编造未出现的信息。";
            let usr = format!("词条标题：{}\n\n参考片段：\n{}", title, excerpt.chars().take(2400).collect::<String>());
            if let Ok(summary) = state
                .ai_gateway
                .chat_complete(Some(&state.config.ai_gateway.chat_strong_logic_code), sys, &usr, 0.2)
                .await
            {
                if !summary.trim().is_empty() {
                    let wiki_id = next_snowflake_id();
                    let _ = sqlx::query(
                        "INSERT INTO kb_wiki_page \
                         (id, tenant_id, kb_id, category_id, title, summary, source_doc_ids, \
                          approval_status, governance_status, source_mode, perm_bucket_hash, \
                          version, need_review, deleted, created_at, updated_at) \
                         VALUES (?, ?, ?, ?, ?, ?, ?, 'DRAFT', 'DRAFT', 'AI_AUTO', ?, 1, 0, 0, NOW(3), NOW(3))",
                    )
                    .bind(wiki_id)
                    .bind(task.tenant_id)
                    .bind(kb_id)
                    .bind(category_id)
                    .bind(&title)
                    .bind(&summary)
                    .bind(&doc_id_json)
                    .bind(&perm_bucket_hash)
                    .execute(&state.db)
                    .await;
                }
            }
        }
    }

    let _ = sqlx::query(
        "UPDATE kb_document SET graph_status = 'DONE', wiki_status = 'DONE', updated_at = NOW(3) \
         WHERE id = ? AND tenant_id = ?",
    )
    .bind(task.doc_id)
    .bind(task.tenant_id)
    .execute(&state.db)
    .await;

    info!(doc_id = task.doc_id, "SLOW_SEMANTIC DOC_INGEST succeeded");
    Ok(())
}

/// 快通道 `DOC_CLEANUP`：清理 Milvus 与 ES 中的文档切片索引。
async fn run_doc_cleanup(state: &KbState, task: &AsyncTaskRow) -> Result<(), GatewayError> {
    let (es_res, milvus_res) = tokio::join!(
        state.es.delete_chunks_by_doc(task.tenant_id, task.doc_id),
        state.milvus.delete_chunks_by_doc(task.tenant_id, task.doc_id)
    );
    es_res?;
    milvus_res?;
    Ok(())
}

/// 慢通道 `WIKI_REBUILD`：基于溯源切片调用 LLM 合成结构化百科，并严格尊重 `HUMAN_LOCKED` 锁定保护。
async fn run_wiki_rebuild(state: &KbState, task: &AsyncTaskRow) -> Result<(), GatewayError> {
    if task.wiki_page_id <= 0 {
        return Ok(());
    }
    let wiki_row = sqlx::query(
        "SELECT id, kb_id, title, source_doc_ids, approval_status, source_mode, perm_bucket_hash \
         FROM kb_wiki_page WHERE id = ? AND tenant_id = ? AND deleted = 0",
    )
    .bind(task.wiki_page_id)
    .bind(task.tenant_id)
    .fetch_optional(&state.db)
    .await
    .map_err(|e| GatewayError::Internal(format!("查询 Wiki 词条失败: {}", e)))?;

    let Some(w) = wiki_row else {
        return Ok(());
    };
    let kb_id: i64 = w.get("kb_id");
    let title: String = w.get("title");
    let approval_status: String = w.get("approval_status");
    let source_mode: String = w
        .try_get::<Option<String>, _>("source_mode")
        .ok()
        .flatten()
        .unwrap_or_else(|| "AI_AUTO".to_string());
    let perm_bucket_hash: String = w
        .try_get::<Option<String>, _>("perm_bucket_hash")
        .ok()
        .flatten()
        .unwrap_or_default();
    let raw_doc_ids: Option<String> = w.try_get("source_doc_ids").ok().flatten();
    let doc_ids: Vec<i64> = raw_doc_ids
        .as_deref()
        .and_then(|s| serde_json::from_str(s).ok())
        .unwrap_or_default();

    if doc_ids.is_empty() {
        return Ok(());
    }

    // 采集前 12 条溯源切片作为合成上下文
    let mut qb: sqlx::QueryBuilder<sqlx::MySql> = sqlx::QueryBuilder::new(
        "SELECT content FROM kb_chunk WHERE tenant_id = ",
    );
    qb.push_bind(task.tenant_id)
        .push(" AND deleted = 0 AND doc_id IN (");
    let mut sep = qb.separated(", ");
    for id in &doc_ids {
        sep.push_bind(*id);
    }
    sep.push_unseparated(") ORDER BY doc_id ASC, id ASC LIMIT 12");

    let chunk_rows = qb
        .build()
        .fetch_all(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询 Wiki 溯源切片失败: {}", e)))?;

    let context: String = chunk_rows
        .into_iter()
        .enumerate()
        .map(|(i, r)| format!("[{}] {}", i + 1, r.get::<String, _>("content")))
        .collect::<Vec<_>>()
        .join("\n\n");

    if context.trim().is_empty() {
        return Ok(());
    }

    let system_prompt = "你是企业知识百科编辑助手。请严格依据提供的参考片段，将核心业务规则、流程与注意事项\
                         提炼为结构化 Markdown 词条正文，不得编造未出现的数据。";
    let user_prompt = format!("词条标题：{}\n\n参考片段：\n{}", title, context);
    let synthesized = state
        .ai_gateway
        .chat_complete(
            Some(&state.config.ai_gateway.chat_strong_logic_code),
            system_prompt,
            &user_prompt,
            0.2,
        )
        .await?;

    if synthesized.is_empty() {
        return Ok(());
    }

    if source_mode.eq_ignore_ascii_case("HUMAN_LOCKED") {
        // 人工锁定词条不直接覆盖正文，落草稿箱待复核
        sqlx::query(
            "UPDATE kb_wiki_page \
             SET draft_title = ?, draft_summary = ?, need_review = 1, \
                 last_change_log = 'AI 自动重合成草稿（因词条已人工锁定，请复核采纳）' \
             WHERE id = ? AND tenant_id = ?",
        )
        .bind(&title)
        .bind(&synthesized)
        .bind(task.wiki_page_id)
        .bind(task.tenant_id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("写入锁定 Wiki 草稿失败: {}", e)))?;
    } else {
        sqlx::query(
            "UPDATE kb_wiki_page \
             SET summary = ?, version = version + 1, last_change_log = 'AI 慢通道自动重合成' \
             WHERE id = ? AND tenant_id = ?",
        )
        .bind(&synthesized)
        .bind(task.wiki_page_id)
        .bind(task.tenant_id)
        .execute(&state.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新 Wiki 正文失败: {}", e)))?;

        if approval_status.eq_ignore_ascii_case("APPROVED") {
            let _ = state
                .es
                .upsert_wiki(&WikiIndexRecord {
                    wiki_id: task.wiki_page_id,
                    tenant_id: task.tenant_id,
                    kb_id,
                    title,
                    summary: synthesized,
                    approval_status,
                    perm_bucket_hash,
                })
                .await;
        }
    }

    info!(wiki_id = task.wiki_page_id, "SLOW_SEMANTIC WIKI_REBUILD succeeded");
    Ok(())
}
