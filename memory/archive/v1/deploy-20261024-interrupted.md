> **导入存档（V1 环境类记忆，原样保留）**
> 来源：C:/Users/Administrator/.codex/memories/imported/zcode/projects/ai-demo-01bdbc04fb88a1b6/deploy-20261024-interrupted.md
> 导入日期：2026-11-21（ADV-25 跨 AI 工具共享 memory 体系）
> 分类：环境类（绑定 2026-10-24 部署事件与具体服务器状态，原样保留）
> 最后验证日期：2026-10-24
> ⚠️ DEPRECATED 风险提示：环境可能已过期，使用前必须重新核实当前环境。凭据值已按安全策略抹除（REDACTED），原值见 Codex 本地记忆。

---
name: deploy-20261024-interrupted
description: 2026-10-24中断部署的恢复实录：分块续传修ssh吞stdin坑、admin-api复活、登录链路三重断裂修复、改信创麒麟镜像重部署；含完整恢复runbook
metadata:
  node_type: memory
  type: project
  originSessionId: session_a0f7015219487de5e48093e8ae4a4bc3
---

2026-10-24 上午-中午完成了 10-24 凌晨中断部署的**恢复**，并按用户要求把镜像全部切成信创栈（见 kylin-xinchuan-images 记忆）：admin-api/admin-gateway 已跑麒麟+Dragonwell 镜像，**登录链路 12/12 全 PASS**（验证码→SM4+MAC 登录→token→核心 API，脚本 `output/sm4-interop/verify-login-captcha.mjs`，跑法 `VITE_SM4_KEY=REDACTED node ...`，验证码答案从远端 Redis `captcha:login:<key>` 读）。凭据值已按安全策略抹除，原值见 Codex 本地记忆。

**恢复过程中修的问题（按发现顺序）：**
- 分块推送脚本 `while read` 里后台 ssh 吃 stdin → 队列提前 EOF 只传 2 块就"完成"（**所有 ssh 必须加 -n**）
- 远端 4 个 admin Dockerfile 是 10-21 旧版（缺 fontconfig/tzdata）→ scp 覆盖
- 3 个迁移 SQL 未应用（zz-add-log-message-id / zz-add-operation-log-index / add-bi-panel-link-expire→data_bi 库）已执行验证
- compose-migrate.json doris-fe mem_limit=6g vs deploy.memory=4G 冲突 → **整个 compose 项目校验失败任何服务都起不动**（对齐 6442450944 修复）
- 麒麟镜像三坑：wget/shadow-utils/useradd -m（见 kylin 记忆）
- 网关 connect-timeout 30s 类型错 + WebClient lb://admin-auth 的 @LoadBalanced 装配变更（见 sc2025-lb-webclient-trap）——后者已本地修码+类补丁热修远端 jar；**全量部署脚本的 tgz 里是旧 jar，重跑 deploy-20261024.sh 后必须重打补丁**（/tmp/gwpatch 类文件 + python zipfile 重写条目保留 compress_type，jar 备份 .pre-lbpatch-20261024）
- compose-migrate 10 个业务服务 restart=no（10-22 三处同步漏此文件）→ 已改 unless-stopped
- 兜底直连已配：Nacos admin-gateway.yaml `gateway.auth.auth-service-url: http://admin-auth:8083`（远端 SERVER_PORT=8083，非代码默认 8084）
- 验证脚本踩坑：用户分页端点是 /api/admin/user/page（/user/list 命中 /user/{id} 路由报 500）；sm4.js 在纯 node 下要补丁 import.meta.env→process.env

**Why:** 中断部署的故障形态层层叠叠（jar损坏/配置类型错/装配变更/探针缺失），逐层排查的顺序和验证方法可复用。

**How to apply:** 恢复中断部署=先通道→迁移→镜像→配置→服务→端到端验证；每步用最小可观测证据（md5/健康/脚本）确认再进下一步。相关：remote-deploy-1-29、core-modules-security-fix、dengbao-gap-review。
