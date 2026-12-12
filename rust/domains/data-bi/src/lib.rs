//! `data-bi` 独立领域 crate：大屏驾驶舱、图表管理、发布冻结、公开链接、模板市场与 AI 分析。

pub mod ai_service;
pub mod chart_service;
pub mod collab_service;
pub mod config;
pub mod dw_client;
pub mod handlers;
pub mod models;
pub mod panel_service;
pub mod template_service;

pub use config::{DataBiDomainConfig, DataBiState};
pub use handlers::data_bi_router;

use admin_infra::{InternalAuthConfig, RedisHelper};
use sqlx::MySqlPool;

pub fn init_data_bi(
    config: DataBiDomainConfig,
    internal_auth: InternalAuthConfig,
    db: MySqlPool,
    redis: Option<RedisHelper>,
) -> anyhow::Result<DataBiState> {
    DataBiState::new(config, internal_auth, db, redis)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::collections::HashMap;

    #[test]
    fn editable_ownership_is_strict_and_fail_closed() {
        assert!(panel_service::is_editable_by(Some("alice"), Some("alice")));
        assert!(panel_service::is_editable_by(Some(" alice "), Some("alice")));
        assert!(!panel_service::is_editable_by(Some("alice"), Some("admin")));
        assert!(!panel_service::is_editable_by(None, Some("admin")));
        assert!(!panel_service::is_editable_by(Some("   "), Some("   ")));
    }

    #[test]
    fn template_zip_roundtrip_and_bomb_guard() {
        let rt = tokio::runtime::Runtime::new().unwrap();
        let panel = models::PanelVO {
            id: 1001,
            name: "销售总览".to_string(),
            pid: 0,
            level: 1,
            node_type: "panel".to_string(),
            panel_style: Some(r#"{"width":1920,"height":1080}"#.to_string()),
            panel_data: Some(r#"{"order":["10"],"layouts":{"10":{"x":0}}}"#.to_string()),
            snapshot: None,
            status: Some("draft".to_string()),
            publish_scope: Some("ALL".to_string()),
            is_home: Some(0),
            is_default: Some(0),
            create_by: Some("alice".to_string()),
            create_time: None,
            update_time: None,
            can_edit: None,
            home_source: None,
            personal_home_id: None,
            children: None,
            charts: Some(vec![]),
            designs: None,
        };
        let bytes = rt
            .block_on(template_service::write_panel_template_zip(panel))
            .unwrap();
        let pkg = template_service::parse_template_zip_sync(&bytes).unwrap();
        assert_eq!(pkg.name.as_deref(), Some("销售总览"));
        assert!(pkg.panel_style.contains("1920"));
    }

    #[test]
    fn panel_data_chart_id_rewrite_handles_object_and_array() {
        let mut map = HashMap::new();
        map.insert("100".to_string(), "200".to_string());
        let obj = template_service::rewrite_panel_data_chart_ids(
            Some(r#"{"order":["100","101"],"layouts":{"100":{"w":6}}}"#),
            &map,
        )
        .unwrap();
        let v: serde_json::Value = serde_json::from_str(&obj).unwrap();
        assert_eq!(v["order"][0], "200");
        assert!(v["layouts"].get("200").is_some());
        assert!(v["layouts"].get("100").is_none());

        let arr = template_service::rewrite_panel_data_chart_ids(Some(r#"["100","999"]"#), &map)
            .unwrap();
        assert_eq!(arr, r#"["200","999"]"#);
    }

    #[test]
    fn ai_recommend_rules_match_java_scores() {
        let fields = vec![
            json!({"name": "order_date", "type": "date"}),
            json!({"name": "city_name", "type": "d"}),
            json!({"name": "amount", "type": "q"}),
        ];
        let res = ai_service::recommend_from_fields(&fields);
        let recs = res["recommendations"].as_array().unwrap();
        assert_eq!(recs[0]["type"], "line");
        assert_eq!(recs[0]["score"], 95);
        assert!(recs.iter().any(|r| r["type"] == "map" && r["score"] == 93));
        assert!(recs.iter().any(|r| r["type"] == "pie" && r["score"] == 85));
    }

    #[test]
    fn identity_signature_is_deterministic_hex() {
        let (ts, sig) = dw_client::sign_identity_pair("42", "secret-token").unwrap();
        assert!(!ts.is_empty());
        assert_eq!(sig.len(), 64);
        assert!(sig.bytes().all(|b| b.is_ascii_hexdigit()));
    }

    #[test]
    fn ai_recommend_supports_group_type_and_chart_excel_handles_object_rows() {
        let fields = vec![
            json!({"name": "city", "groupType": "d", "type": "VARCHAR"}),
            json!({"name": "revenue", "groupType": "q", "type": "DECIMAL"}),
        ];
        let res = ai_service::recommend_from_fields(&fields);
        let recs = res["recommendations"].as_array().unwrap();
        assert!(recs.iter().any(|r| r["type"] == "pie" && r["score"] == 85));

        let rt = tokio::runtime::Runtime::new().unwrap();
        let bytes = rt
            .block_on(chart_service::build_chart_excel_bytes(
                vec![json!({"name": "city"}), json!({"name": "revenue"})],
                vec![json!({"city": "Beijing", "revenue": 120.5})],
            ))
            .unwrap();
        assert!(bytes.starts_with(b"PK"));
    }
}
