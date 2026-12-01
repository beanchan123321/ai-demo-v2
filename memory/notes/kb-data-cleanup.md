# KB 基础数据四存储清零

- 日期：2026-12-01
- 状态：已完成
- 触发：Bean 明确授权的一次性 KB 基础数据重置
- 范围：知识空间、分类、文档、审批记录、LLM Wiki（`kb_wiki_page`），并同步清理 ES、Milvus、Neo4j

## 现状

清理前基线：

| 存储 | 对象 | 基线 |
| --- | --- | --- |
| MySQL | `kb_base` | 10 |
| MySQL | `kb_category` | 18 |
| MySQL | `kb_document` | 12 |
| MySQL | `kb_chunk` | 26 |
| MySQL | `kb_approval_record` | 52 |
| MySQL | `kb_wiki_page` | 1 |
| ES | `kb_chunk_idx` | 4 docs |
| Milvus | `kb_chunk_vec` | collection 存在 |
| Neo4j | 节点 / 关系 | 0 / 0 |

清理后复核：MySQL 相关业务表 `COUNT(*)` 均为 0；ES 已删除 `kb_chunk_idx` 且 `_cat/indices` 无残留索引；Milvus 已 drop `kb_chunk_vec` 且 collections 为空；Neo4j 清理前后均为 0 节点、0 关系。Docker 环境当时 19 个容器全部 Up（healthy），包含 ES、Milvus、Neo4j，无需额外拉起。

## 根因

本次属于显式授权的数据重置治理操作，不是代码缺陷。KB 数据分散在 MySQL、ES 和 Milvus 中，Neo4j 当时无图谱节点依赖；仅清空 MySQL 会留下检索索引和向量集合残留，因此必须按各存储的语义逐项清理，并在每个存储层复核清零结果。

## 结论

- MySQL：相关知识库业务表已 TRUNCATE 清零，chat、eval 相关表本来就为 0，未做多余操作。
- ES：`kb_chunk_idx` 已删除，删除请求返回 `acknowledged: true`。
- Milvus：`kb_chunk_vec` 已 drop，返回 `code: 0`。
- Neo4j：原本为空，未执行删除，保持 0 节点、0 关系。
- 保留项：未授权范围内的 `ont_*` 表未删除；`api/kb-service/src/main/resources/db/migration/` 的 V1~V10 脚本、表结构和 `flyway_schema_history_kb` 保留。
- 应用侧影响：kb-service 重启后 ES 索引由应用自动重建属于正常行为，不代表数据残留。

## 复用条件

后续再次重置 KB 基础数据时，必须按 MySQL、ES、Milvus、Neo4j 四个存储逐项清理，并在每个存储层用读取类命令复核清零结果，不能只以服务日志或接口返回作为唯一依据。`ont_*` 表、Flyway 脚本、表结构和迁移历史默认保留；涉及其他业务表或基础设施数据时需要另行显式授权。连接凭据与部署参数以 `ops/.env` 为准，不得写入本笔记。
