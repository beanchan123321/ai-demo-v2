<!--
导入头（ADV-25，导入日期 2026-11-21）
来源：C:/Users/Administrator/.codex/memories/imported/zcode/projects/ai-demo-01bdbc04fb88a1b6/k26-connections-and-secrets.md
分类：环境类（原样保留）
最后验证日期：2026-11-04
风险提示：DEPRECATED RISK——本篇为 26 生产环境凭据与连接事实快照，环境可能已变更；任何使用前必须对当前环境重新核实。
凭据处理：凭据值已按安全策略抹除（REDACTED），原值见 Codex 本地记忆（上述来源文件）。
-->

# 26 生产 K8s 的 MySQL/Redis/Nacos 连接信息与 Secret 结构（2026-11-04 补全）

26（192.168.1.26，K8s namespace `ai-demo`）实测连接信息（2026-11-04 查证并补全 Secret）：

- MySQL：`ai-mysql.ai-demo.svc.cluster.local:3306`，root=REDACTED，ai_user=REDACTED（Nacos 自身也用 ai_user 连 nacos_config 库）
- Redis：`ai-redis.ai-demo.svc.cluster.local:6379`，requirepass=REDACTED
- Nacos：`ai-nacos.ai-demo.svc.cluster.local:8848`（API+Console 同端口；9848/9849 gRPC），用户 `nacos` / REDACTED（登录 API 实测 globalAdmin 通过），identity=REDACTED，auth-token 在 `ai-nacos-secret/auth-token`
- MinIO：`milvus-minio:9000`，账号/口令=REDACTED（minioadmin 默认对）
- ES：`ai-elasticsearch:9200`，security=false（26、29 都是），无历史密码；为补 Secret 新预置 `elastic-password`=REDACTED，等 B1-1 重放时按手册 reset-password 对齐

关键状态：
- 中间件在 26 是字面量编排（密码写死在 Deployment env/args），仓库 `k8s/kylin26-middleware/*.yaml`（secretKeyRef 版）尚未重放
- 业务服务只从 Secret 引用 4 键：ai-app-secret 的 internal-token/jwt-secret/sm4-key + ai-nacos-secret/password；DB/Redis 连接全走 Nacos 配置中心 public namespace 的「k26 覆盖段」
- 2026-11-04 部署轮（镜像 tag 20261104）曾把两个 Secret 重建到只剩 4 键，后经 merge patch 补全到与清单对齐（9+3 键），原键未动
- 外部访问一律 ssh root@192.168.1.26 + kubectl port-forward（等保：无 NodePort）；Nacos 登录 API：POST /nacos/v1/auth/login

相关主题：见 memory/notes/k8s-middleware-migration-playbook.md、memory/archive/v1/ 下 26 环境其他条目。
