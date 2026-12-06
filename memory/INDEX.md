# memory INDEX

> 仓库高频记忆入口（66 篇全量清单见 [ARCHIVE-INDEX.md](ARCHIVE-INDEX.md)）。每篇一行：主题 | 一句话结论 | 来源 | 最后验证日期。
> 使用规则见 AGENTS.md「项目 memory」段；memory 是经验不是规范，与 docs/standards 冲突时以规范为准。
> 含环境细节的笔记与 archive/v1/ 使用前必须重新核实当前环境；过期内容标 DEPRECATED 并注明替代条目，不静默删除。
> 导入来源：Codex 本地记忆 imported/zcode/ai-demo（2026-11-21，ADV-25 全量导入，38 篇源笔记合并为 36 个文件）。

## 高频复用笔记

| 笔记 | 主题 | 一句话结论 | 最后验证 |
| --- | --- | --- | --- |
| [micro-frontend-architecture.md](notes/micro-frontend-architecture.md) | 微前端落地模式 | MF 动态注册+路由契约+种子ID纪律；envDir 指向 web/ 保 SM4 与守卫吐司双保险 | 2026-11-24 |
| [compose-baseline-v2.md](notes/compose-baseline-v2.md) | Compose 编排基线 | .sql init 不展开环境变量必须用 .sh；profiles 隔离数据栈/监控 | 2026-11-22 |
| [kb-service-phase0.md](notes/kb-service-phase0.md) | kb-service 落地 | 8092 接网关；Flyway 独立历史表+deleted=id 唯一键；baseline-version 统一为 1（ADV-142） | 2026-11-28 |
| [sca-boot4-nacos-prefix-migration.md](notes/sca-boot4-nacos-prefix-migration.md) | Boot4 Nacos 前缀迁移 | config 侧 spring.nacos.* 与 discovery 侧不对称；凭据须双前缀注入 | 2026-11-22 |
| [sc2025-lb-webclient-trap.md](notes/sc2025-lb-webclient-trap.md) | SC 2025.1 装配陷阱 | WebClient.Builder 须自带 @LoadBalanced；SCG connect-timeout 是整数毫秒 | 2026-10-24 |
| [bi-dataset-conventions.md](notes/bi-dataset-conventions.md) | BI 数据集约定 | 参数化 SQL 字段回退读取+系统注入参数；Doris 丢子查询内无 LIMIT 的 ORDER BY | 2026-10-22 |
| [data-sync-architecture.md](notes/data-sync-architecture.md) | SeaTunnel CDC 关键坑 | 稳定性全在调度与锁：线程池/分布式锁/server-id 防撞/时区 | 2026-10-22 |
| [dw-cdc-restart-and-guards.md](notes/dw-cdc-restart-and-guards.md) | CDC 重启护栏 | 三层防双作业：接管护栏+轮询 CAS+唯一 jobName 后缀；健康看 metrics 增长 | 2026-11-05 |
| [build-env-gotchas.md](notes/build-env-gotchas.md) | 构建环境陷阱 | Maven 镜像负缓存要 -U 强刷；.gitignore 的 memory/ 规则会误伤源码目录 | 2026-10-24 |
| [integration-test-env.md](notes/integration-test-env.md) | Testcontainers 环境 | ≥1.21.4+本地 mysql:8.4+禁 ryuk+surefire 注入密钥；tinyInt1isBit=false | 2026-10-23 |
| [deploy-29-build-and-njet-traps.md](notes/deploy-29-build-and-njet-traps.md) | .29 部署链陷阱 | compose 无 build 段 build 是静默空操作；bind mount 跟 inode，dist 不能 mv 交换 | 2026-10-30 |
| [k8s-middleware-migration-playbook.md](notes/k8s-middleware-migration-playbook.md) | K8s 中间件迁移手册 | 配置中心化三类例外留 manifest env；njet 必须 FQDN；大镜像落盘三段式 | 2026-11-04 |
| [core-modules-security-fix.md](notes/core-modules-security-fix.md) | 核心模块安全加固 | 静默失效陷阱：YAML 不生效、旧前缀不识别、密钥 setter 可被 Nacos 覆盖 | 2026-10-24 |
| [b2a3-identity-header-signing-trap.md](notes/b2a3-identity-header-signing-trap.md) | 身份头签名守卫 | 服务间转发身份头必须同步补签 X-User-Ts/X-User-Sig，否则下游 fail-closed 401 | 2026-11-04 |
| [sm4-etm-interop.md](notes/sm4-etm-interop.md) | SM4 EtM 方案 | MAC 输入是 hex 串 ASCII 字节；前后端开关同步；离线解密 output:'array' | 2026-10-27 |
| [enterprise-hub-positioning.md](notes/enterprise-hub-positioning.md) | 项目定位 | 企业智能中枢六大能力；唯一定义在根 AGENTS.md「项目定位」段 | 2026-11-22 |
| [jira-assignee-default.md](notes/jira-assignee-default.md) | Jira 受托人默认规则 | ADV 建单显式 assignee；未指定默认创建者本人（SPEC-TASK-MANAGEMENT-09） | 2026-11-21 |
| [jira-first-workflow.md](notes/jira-first-workflow.md) | Jira-first 工作流 | TM10 全员规则+13 单元归口 Epic+unit 标签；MCP 参数格式变更清单 | 2026-11-22 |
| [doc-three-way-split.md](notes/doc-three-way-split.md) | 文档三分法 | 需求/产品方案/技术方案三分离，三类职责与引用链规则 | 2026-11-21 |
| [code-gen-tagging-convention.md](notes/code-gen-tagging-convention.md) | AI 代码标注约定 | AI 生成代码必须打 AI-GEN 标签，权威定义以仓库根文件为准 | 2026-11-04 |
| [governance-hash-rotation-runbook.md](notes/governance-hash-rotation-runbook.md) | 哈希轮换 runbook | 双处轮换哈希（canonical UTF-8/LF，单级 previous）；行级精确匹配+次数断言 | 2026-11-28 |
| [multi-agent-stall-monitoring.md](notes/multi-agent-stall-monitoring.md) | 多 agent 停滞监控 | 滚动写入窗口判空转，两轮零写入即中断接管；写入分批落盘+HANDOFF 纪律 | 2026-11-22 |
| [v1-toolchain-integration-adv127.md](notes/v1-toolchain-integration-adv127.md) | V1 工具链整合 | 安全门禁三件套+GitNexus 图谱已生效；GitNexus 须便携 Node22 入口 | 2026-11-22 |
| [daily-dev-graph-and-tiered-quality.md](notes/daily-dev-graph-and-tiered-quality.md) | 图谱+分级质量 | 日常用 GitNexus 定位+quality:quick/standard/all；post-commit 同步图谱 | 2026-11-27 |
| [antigravity-codex-sync-20261128.md](notes/antigravity-codex-sync-20261128.md) | 双工具共享记忆 | Junction 共享 skills/MCP/记忆；软链唯一可行路径是 WMI 服务进程 mklink | 2026-11-28 |
| [adv141-db-split-er-closed-loop.md](notes/adv141-db-split-er-closed-loop.md) | 数据库拆库与四步闭环 | 微服务独立库落地、ER 图标准生成链、长任务列清单登记 Jira 固化为 SPEC-TM-10 | 2026-11-28 |
| [flyway-baseline-standard-adv142.md](notes/flyway-baseline-standard-adv142.md) | Flyway 全模块基线标准 | 7 模块接入+admin-auth 豁免、baseline-version=1 语义、根 POM version-less 条目覆盖 parent BOM 的坑 | 2026-11-28 |
| [adv143-service-restart-mysql-governance.md](notes/adv143-service-restart-mysql-governance.md) | 服务重启与 MySQL 治理 | COPY 旧 jar 缓存坑、init 字典序建库先于跨库种子、02 种子拼接丢换行、Flyway DDL 权限先行 | 2026-11-28 |
| [ai-gateway-zcode-migration-20261128.md](notes/ai-gateway-zcode-migration-20261128.md) | ocr/kodus 网关迁移 | 两工具 LLM 切至本机 zcode 网关 18080；容器内必须 host.docker.internal，kodus 改 .env 后须重建容器 | 2026-11-28 |
| [agent-hardcode-to-config-adv193.md](notes/agent-hardcode-to-config-adv193.md) | Agent 编排去硬编码 | 能力路由/动作词/工具边界进配置，委派规则进 Agent 提示词，代码只留协议与通用启发式 | 2026-12-05 |
| [adv244-content-versioning-permission.md](notes/adv244-content-versioning-permission.md) | 内容版本化与接口权限登记 | 新接口 403 常因缺 `sys_permission.api_path`；内容正文进 DB，权限快照需刷新，init 与 migration 都要幂等 | 2026-12-06 |
| [graph-gate-agent-config-sync.md](notes/graph-gate-agent-config-sync.md) | 图谱强制步骤注入 | 工具注册≠使用绑定：TOML+runbook 双入口注入 context/impact+detect-changes 才生效；哈希轮换走 runbook | 2026-11-28 |
| [codex-local-access-504-gateway.md](notes/codex-local-access-504-gateway.md) | Codex 本地网关 504 | cockpit-tools 上游排队超时吐 504 且重启会回写 config.toml 重试为 0；持久修复走其界面超时/overload retry 设置 | 2026-11-28 |
| [requirements-product-sync-rule.md](notes/requirements-product-sync-rule.md) | 需求/产品文档同步规则 | ADV-144：model_decision 触发四步闭环 + product_manager 唯一写者 + NOT_RUN 台账；三域欠账 ADV-145 | 2026-11-28 |
| [architecture-tech-doc-sync-rule.md](notes/architecture-tech-doc-sync-rule.md) | 技术架构文档同步规则 | ADV-146 规则落地 + ADV-147 收口：三域 CURRENT/ADR 建档、Notion 02 分区三子页、「待建」清零（含 Notion create_pages/update_content 实操坑） | 2026-11-29 |
| [notion-doc-sync-rule.md](notes/notion-doc-sync-rule.md) | Notion 同步红线统一规则 | ADV-148 全单元统一触发 + 分区×写者归属 + NOT_RUN 降级台账；ADV-150 全量分区盘点补传与出错代理处置经验 | 2026-11-29 |
| [kodus-ocr-integration.md](notes/kodus-ocr-integration.md) | kodus/ocr 审查工具链 | ADV-144/149：三层分工（kodus PR级/ocr 本地diff/Sonar静态门禁）+ 五角色分配 + MCP 双端独立配置（junction 不覆盖 MCP） | 2026-11-28 |
| [v1-testgen-port-adv151.md](notes/v1-testgen-port-adv151.md) | V1 testgen 单测生成移植 | ADV-151：EvoLLM 混合生成落 quality/testgen/（zcode 网关 glm-5.3-flash）+ 双角色分配 + AI 产物 out/ 暂存红线；ast-grep/JMeter 已就绪不重复 | 2026-11-29 |
| [adv152-full-quality-chain-drill.md](notes/adv152-full-quality-chain-drill.md) | ADV-152 全量质量链练兵 | Sonar 51 条清零+15 profile 最高化、kodus/ocr 两轮评审闭环、SqlIdentifier 集中校验模式、ocr --concurrency 2 防限流、SonarCloud Automatic Analysis 只能网页端关 | 2026-11-29 |
| [adv153-single-session-no-subagent.md](notes/adv153-single-session-no-subagent.md) | 单会话禁用子 Agent | ADV-153：双端禁 spawn，13 单元降级主会话角色指令库（runbook 唯一依据）；TOML/MD/同步脚本删除，40 资产哈希轮换，verify 1819 项全绿 | 2026-11-29 |
| [adv154-rules-skills-match-audit.md](notes/adv154-rules-skills-match-audit.md) | 双端规则与 Skill 匹配审计 | ADV-154：20 规则+11 技能双端全可达无选择性遗忘；3 处低风险缺口待 Bean 决策（security-baseline 未列、drawio-skill 无 registry 行、diagram runbook 薄）；镜像 md5 全量一致 | 2026-11-29 |
| [adv155-drawio-all-roles-governance.md](notes/adv155-drawio-all-roles-governance.md) | drawio-skill 全员登记收口 | ADV-155：13 单元 skills 全挂 drawio-skill、批准资产第 10 个 Skill、AGENTS.md 安全基线修补说明、diagram 规则双 runbook 直链；16 资产哈希轮换，verify 1833 项全绿 | 2026-11-29 |
| [adv161-phase0-hierarchy.md](notes/adv161-phase0-hierarchy.md) | Phase 0 层级绑定门禁 | ADV-161：Epic → Story → 执行 Task 强制绑定，拒绝孤立 Story 与 `task_key==epic_key`，active 指针须同层级；phase0_guard 为唯一注册 Hook，policy_guard 仅兼容委托 | 2026-12-03 |
| [adv152-sonar-batch2-187-files.md](notes/adv152-sonar-batch2-187-files.md) | ADV-152 批次2 187 文件修复 | 全仓 verify 必须先于 commit、Lombok static 字段访问器坑、CRLF 归一化虚增提交核对法、sonar CLI secrets 扫描入口、本地复扫 BLOCKER 清零 CRITICAL 148 | 2026-11-29 |
| [adv152-sonar-batch34-critical-clear.md](notes/adv152-sonar-batch34-critical-clear.md) | ADV-152 批次3/4 CRITICAL 收口 + 批次5 全清 | 复杂度拆分四模式（参数表化/事务回调/转换器/装配下沉）、拆方法丢 return 教训、S1192 同文件全量 rg 核对、record 常量前置；批次5 本地复扫 257→1（S2143 文件级问题 @SuppressWarnings/NOSONAR 均无效，需 Sonar transition accept），安全类 8 条为规则抑制非整改 | 2026-11-30 |
| [kb-dev-guardrails.md](notes/kb-dev-guardrails.md) | KB 前后端开发与体验红线 | 禁 URL 暴露雪花 ID（改用 navContext）、搜索栏 Search+Reset+8px 间距、useRefreshSpin 整圈刷新、OperationLog+logback 必接、退回草稿清产物、check-kb-standards.py 静态门禁；归档守卫四入口全覆盖、版本链双向追溯（ADV-156） | 2026-12-01 |
| [kb-data-cleanup.md](notes/kb-data-cleanup.md) | KB 基础数据四存储清零 | MySQL 业务表、ES、Milvus、Neo4j 已统一清理并复核，保留表结构与迁移历史 | 2026-12-01 |
| [dw-doris-cleanup.md](notes/dw-doris-cleanup.md) | 数据仓与 Doris 清零重建 | MySQL data_warehouse 业务表 TRUNCATE+Doris 删卷重建；WSL2 需 swapoff -a 且重设 root 密码与 workload group | 2026-12-01 |

## 其余笔记

其余一次性任务与专项排障记录（登录排障、UI 批次、V1 迁移、Figma 视觉、ONES 历史口径等）见 [ARCHIVE-INDEX.md](ARCHIVE-INDEX.md) 全量清单；原文件均保留在 memory/notes/ 下。

## archive/v1/（环境类原样保留 3 篇）

| 笔记 | 主题 | 最后验证 |
| --- | --- | --- |
| [deploy-20261024-interrupted.md](archive/v1/deploy-20261024-interrupted.md) | 中断部署恢复 runbook | 2026-10-24 |
| [k26-connections-and-secrets.md](archive/v1/k26-connections-and-secrets.md) | 26 环境连接与凭据结构（值已抹除） | 2026-11-04 |
| [server-192-168-1-26-kylin.md](archive/v1/server-192-168-1-26-kylin.md) | .26 麒麟部署目标机实态（密码已抹除） | 2026-10-26 |

## 写入纪律

- 任务收尾新增经验：写 `memory/notes/<topic>.md`（现状/根因/结论/复用条件四段+头部元数据）；高频条目在本表追加一行，其余仅在 ARCHIVE-INDEX.md 登记。追加不覆盖他人条目，主控负责去重与一致性。
- Hook 白名单仅放行 `memory/` 目录整体；密钥正则与删除禁令继续生效。
