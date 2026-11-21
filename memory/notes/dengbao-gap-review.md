---
topic: 安全合规
conclusion: 等保整改三批落地后，真正的长期风险在"配置写死宿主机地址"与"仓库默认口令残留"，加固后必须全链路验证
source: dengbao-gap-review.md
last_verified: 2026-10-25
class: mixed
---

# 等保 2.0 三级差距整改（2026-10-23~10-25 三批）

## 现状

v1 按等保三级全项目差距检查后三批整改（代码层+部署层），自审报告 `docs/等保与信创合规审查报告.md`：

- **代码/配置批（10-23）**：密钥出库（compose 全部 .env 外部化 + AI Key `${AI_API_KEY:disabled}` + 前端 sm4.js 删硬编码回退）；白名单收紧；按钮级权限；refresh token 反向索引吊销；强制改密拦截；BI Dataset/Panel 所有权校验；XSS sanitize；分享链接过期+密码；审计保留 90→200 天；PII 脱敏；上传危险扩展名黑名单。
- **双因素批（10-24）**：图形验证码（Redis 120s 一次性）；TOTP 双因素（密钥 SM4 加密落库，两步登录 preAuthToken，**完全离线可用**，唯一硬性要求=时钟同步 ±30s）；历史密码校验；Redis requirepass；HTTPS（nginx TLS1.2/1.3+HSTS）；全服务 TZ=Asia/Shanghai；验证码镜像 fontconfig。
- **加固批（10-25 深夜）**：备份先行后，业务端口全部收敛 127.0.0.1（防直连伪造身份头）；heapdump 关闭；Redis/MySQL/Doris/Nacos 全部强口令+认证；JWT_SECRET/SM4_KEY 全量轮换；ES/Milvus/MinIO/etcd 停用；actuator 收敛；CSP/XFO 安全头（njet add_header 不跨级继承，须写进 location）；前端 30 分钟空闲超时；@OperationLog 补齐；备份 cron 02:00 留 7 天。

## 根因

加固的最大次生风险是"静态假设失效"：所有配置写死宿主机地址的（compose env/dw_datasource）在端口收敛后全部断连；仓库 nacos-config/*.yaml 残留旧默认口令，重跑导入脚本会回滚密钥。

## 结论

- **密钥轮换后必须全链路验证**（登录链=验证码+新口令+TOTP 重加密+新 JWT），并同步改密钥消费方（前端 .env.local+dist 重建）。
- compose env 完全压过 Nacos yaml（processlist 实证）——Nacos 配置占位符化（`${MYSQL_PASSWORD:...}`）后 import-to-nacos.ps1 才能随时安全重推。
- 端口收敛类加固前，先全仓搜"写死宿主机 IP"的配置；收敛后改 docker 域名（nacos/mysql/redis/...）。
- 遗留口径：SeaTunnel CDC 任务定义内嵌提交时凭据，停摆需经"数据同步"页停用→启用重提交；RocketMQ ACL 未启用；git 历史 BFG 清理与 PII 字段加密未做；信创长线（openGauss/中间件麒麟化/国密全栈）单列。
- TOTP 报"动态码一直错"排查序：手机 NTP → 服务器 chronyd → 容器 TZ。

## 复用条件

- 等保测评/内网加固项目通用（清单化 P0：端口收敛/heapdump/中间件口令/密钥轮换/审计）；v1 特定：IP、端口、密钥值全部绑定当时环境（最后验证 2026-10-25），一切以当前环境核实为准。
