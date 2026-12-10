//! RAG 高级检索增强策略（纯 Rust 实现）。
//!
//! 对齐 Java `QuerySynonymService`、`WindowIntervalMerger`、`MmrReranker`：
//! - `expand_query_with_synonyms`：基于 `kb_synonym`（V15）与 60s `moka` 缓存扩展企业黑话与同义词；
//! - `merge_overlapping_hits`：预计算字符 2-gram 合并同一文档内重叠/重复片段；
//! - `mmr_rerank`：预计算 2-gram Jaccard 矩阵的最大边际相关性（MMR）多样性重排。

use crate::retrieval::DebugHitVO;
use crate::KbState;
use sqlx::Row;
use std::collections::HashSet;
use std::sync::Arc;

/// 查询 V15 `kb_synonym` 表（60s `moka` 缓存）扩展问句中的企业同义词与黑话（最多追加 6 个扩展词）。
pub async fn expand_query_with_synonyms(
    state: &KbState,
    tenant_id: i64,
    kb_id: Option<i64>,
    query: &str,
) -> String {
    let cache_key = (tenant_id, kb_id.unwrap_or(0));
    let entries = if let Some(cached) = state.synonym_cache.get(&cache_key).await {
        cached
    } else {
        let rows = match sqlx::query(
            "SELECT term, synonyms FROM kb_synonym \
             WHERE tenant_id = ? AND deleted = 0 AND (kb_id IS NULL OR kb_id = ?) \
             LIMIT 200",
        )
        .bind(tenant_id)
        .bind(cache_key.1)
        .fetch_all(&state.db)
        .await
        {
            Ok(r) => r,
            Err(_) => return query.to_string(),
        };

        let parsed: Vec<(String, Vec<String>)> = rows
            .into_iter()
            .map(|r| {
                let term: String = r.try_get("term").unwrap_or_default();
                let syns: String = r.try_get("synonyms").unwrap_or_default();
                let syn_list: Vec<String> = syns
                    .split(',')
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_string)
                    .collect();
                (term, syn_list)
            })
            .collect();
        let arc = Arc::new(parsed);
        state.synonym_cache.insert(cache_key, arc.clone()).await;
        arc
    };

    let mut extra_terms: Vec<String> = Vec::new();
    let lower_query = query.to_lowercase();

    for (term, syn_list) in entries.iter() {
        let matched_term = !term.is_empty() && lower_query.contains(&term.to_lowercase());
        let matched_syn = syn_list
            .iter()
            .any(|s| lower_query.contains(&s.to_lowercase()));

        if matched_term {
            for s in syn_list {
                if !lower_query.contains(&s.to_lowercase())
                    && !extra_terms.iter().any(|e| e.eq_ignore_ascii_case(s))
                {
                    extra_terms.push(s.clone());
                }
            }
        } else if matched_syn && !term.is_empty() && !extra_terms.contains(term) {
            extra_terms.push(term.clone());
        }

        if extra_terms.len() >= 6 {
            break;
        }
    }

    if extra_terms.is_empty() {
        query.to_string()
    } else {
        extra_terms.truncate(6);
        format!("{} {}", query, extra_terms.join(" "))
    }
}

/// 合并同一文档内高度重叠的命中窗口，保留最高分并去重（预计算 2-gram 集合避免重复分配）。
pub fn merge_overlapping_hits(hits: Vec<DebugHitVO>) -> Vec<DebugHitVO> {
    let mut out: Vec<(DebugHitVO, HashSet<(char, char)>)> = Vec::with_capacity(hits.len());
    for hit in hits {
        let grams = char_bigrams(&hit.content);
        let duplicate = out.iter().any(|(existing, existing_grams)| {
            existing.doc_id == hit.doc_id && jaccard_sets(existing_grams, &grams) >= 0.80
        });
        if !duplicate {
            out.push((hit, grams));
        }
    }
    out.into_iter().map(|(h, _)| h).collect()
}

/// MMR（Maximal Marginal Relevance）多样性重排：`score = lambda * rel - (1 - lambda) * max_sim`。
pub fn mmr_rerank(mut candidates: Vec<DebugHitVO>, lambda: f64, top_k: usize) -> Vec<DebugHitVO> {
    if candidates.len() <= 1 || top_k == 0 {
        candidates.truncate(top_k);
        return candidates;
    }
    let lambda = lambda.clamp(0.1, 1.0);
    let max_score = candidates
        .iter()
        .map(|c| c.final_score)
        .fold(0.0_f64, f64::max)
        .max(1e-6);

    // 预计算全部候选的字符 2-gram，避免内层 O(k*n) 重复分词与 HashSet 分配
    let mut pool: Vec<(DebugHitVO, HashSet<(char, char)>)> = candidates
        .into_iter()
        .map(|c| {
            let g = char_bigrams(&c.content);
            (c, g)
        })
        .collect();

    let mut selected: Vec<(DebugHitVO, HashSet<(char, char)>)> =
        Vec::with_capacity(top_k.min(pool.len()));
    selected.push(pool.remove(0));

    while selected.len() < top_k && !pool.is_empty() {
        let mut best_idx = 0usize;
        let mut best_mmr = f64::NEG_INFINITY;

        for (idx, (cand, cand_grams)) in pool.iter().enumerate() {
            let rel = (cand.final_score / max_score).clamp(0.0, 1.0);
            let max_sim = selected
                .iter()
                .map(|(_, sel_grams)| jaccard_sets(sel_grams, cand_grams))
                .fold(0.0_f64, f64::max);
            let mmr = lambda * rel - (1.0 - lambda) * max_sim;
            if mmr > best_mmr {
                best_mmr = mmr;
                best_idx = idx;
            }
        }
        selected.push(pool.remove(best_idx));
    }
    selected.into_iter().map(|(h, _)| h).collect()
}

fn jaccard_sets(sa: &HashSet<(char, char)>, sb: &HashSet<(char, char)>) -> f64 {
    if sa.is_empty() || sb.is_empty() {
        return 0.0;
    }
    let inter = sa.intersection(sb).count() as f64;
    let union = (sa.len() + sb.len()) as f64 - inter;
    if union <= 0.0 {
        0.0
    } else {
        inter / union
    }
}

fn char_bigrams(text: &str) -> HashSet<(char, char)> {
    let chars: Vec<char> = text.chars().filter(|c| !c.is_whitespace()).collect();
    let mut set = HashSet::with_capacity(chars.len());
    for w in chars.windows(2) {
        set.insert((w[0], w[1]));
    }
    set
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mk_hit(id: i64, doc_id: i64, content: &str, score: f64) -> DebugHitVO {
        DebugHitVO {
            chunk_id: id,
            doc_id,
            kb_id: 1,
            doc_title: "doc".to_string(),
            content: content.to_string(),
            window_content: content.to_string(),
            vector_score: None,
            bm25_score: None,
            rrf_score: score,
            rerank_score: Some(score),
            final_score: score,
            source: "HYBRID".to_string(),
        }
    }

    #[test]
    fn mmr_promotes_diverse_document_over_near_duplicate() {
        let hits = vec![
            mk_hit(1, 10, "差旅住宿报销标准一线城市每晚600元", 0.95),
            mk_hit(2, 10, "差旅住宿报销标准一线城市每晚600元上限", 0.93),
            mk_hit(3, 11, "交通高铁二等座与机票经济舱实报实销规定", 0.88),
        ];
        let reranked = mmr_rerank(hits, 0.7, 2);
        assert_eq!(reranked.len(), 2);
        assert_eq!(reranked[0].chunk_id, 1);
        assert_eq!(reranked[1].chunk_id, 3);
    }
}
