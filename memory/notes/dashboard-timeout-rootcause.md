---
topic: BI性能
conclusion: 浏览器报"请求超时"先对照网关日志；SM4 大响应 JS 解密阻塞主线程是超时真因；治本靠数据瘦身而非关加密
source: dashboard-timeout-rootcause.md
last_verified: 2026-10-25
class: mixed
---

# dashboard 超时根因链与 BI 数据治理

## 现状

v1 2026-10-24 dashboard "请求超时"排查（浏览器实测 + 网关 ACCESS 对照）：

- **根因链**：并发拉 10 个 API，其中 chart/data 响应 2.5MB → 前端 sm-crypto 纯 JS 解密 ~12s 同步阻塞主线程 → 其余请求的 axios 15s 超时定时器被拖延触发。**服务端全程无辜**（ACCESS 日志全部 104-930ms 200）。
- **止血**：SM4 加密响应阈值（`aidemo.security.sm4-response-encrypt-max-bytes`）8MB→1MB，超限明文透传（前端按 X-Encrypt-Type 头自适应）。
- **治本（用户拍板保留全加密，阈值回调 64MB）**：数据侧瘦身——SQL 砍长文本列（会议概览 8.3MB→2.6MB）、概览 resultCount 10 万→200、大列表 offset 分页拉全量、终端/MCU/巡检数据集加组织行级过滤（系统注入 CURRENT_DEPT_AND_CHILDREN）。终态全加密下 dashboard 20 个 API 0 超时。

## 根因

纯 JS 的 SM4 解密 ~5s/MB，大响应在网关加密（膨胀 1.33x）+ 浏览器解密两端都慢；数据集长文本列与无过滤全量查询把响应撑大。浏览器侧的超时定时器与服务端耗时完全解耦，只看服务端日志会误判。

## 结论

- **凡浏览器报超时先对照网关 ACCESS 日志再下结论**。
- 大响应治理优先级：砍列/瘦身 > 分页 > 缓存；SM4 全加密时代响应体瘦身是唯一正解（缓存只省数据层不省加解密信封层）。
- OFFSET 分页必须配 `ORDER BY 1,2,...,N`（全投影列序号）且**从第 1 页就生效**——无排序时 Doris 并行扫描页间顺序漂移产生重复；只对 offset>0 排序则首页与后续页错位。
- 数据集字段改动有**四层缓存必须同步刷**：dw_dataset_field 记录、Redis `dw:dw:fields::<tableId>`、前端 sessionStorage datasetMetaCache（5min）、SQL 本身。
- 组织过滤数据集注意：bindField 必须在字段白名单；公开分享页无用户身份，**数据集 SQL 禁用 CURRENT_USER_* 系统注入参数**（用分享者上下文快照机制）。
- localStorage 残留 `mustChangePwd=true` 会把所有页面重定向到改密页——用户重新登录一次即清除。
- **任何 DB 口令轮换，先停 SeaTunnel 全量刷新调度再换凭据**：曾发生任务带旧凭据"先 TRUNCATE 目标表、源读取被拒后未写回"→ 空表事故。回灌方法：MySQL 导 TSV → Doris Stream Load（8030，`-H "Expect:"` 必须，"no 100-continue header" 报错是误报，以行数复核为准）→ POST /api/warehouse/materialized/refresh/{tableName} 触发物化刷新。

## 复用条件

- 加密传输 + 大数据量看板的任何项目；Doris/物化表 + CDC 链路的组织级数据治理。雪花 ID 在 JSON/脚本里一律字符串传（19 位超 JS 安全整数）。v1 特定数据集 ID/行数绑定当时环境（最后验证 2026-10-25）。
