# memory INDEX

> 仓库唯一记忆入口。每篇一行：主题 | 一句话结论 | 来源 | 最后验证日期。
> 使用规则见 AGENTS.md「项目 memory」段；memory 是经验不是规范，与 docs/standards 冲突时以规范为准。
> 含环境细节的笔记与 archive/v1/ 使用前必须重新核实当前环境；过期内容标 DEPRECATED 并注明替代条目，不静默删除。
> 导入来源：Codex 本地记忆 imported/zcode/ai-demo（2026-11-21，ADV-25 全量导入，38 篇源笔记合并为 36 个文件）。

## notes/（主题笔记 55 篇）

| 笔记 | 主题 | 一句话结论 | 来源 | 最后验证 |
| --- | --- | --- | --- | --- |
| [air-gap-audit.md](notes/air-gap-audit.md) | 断网外网依赖审计方法与结论 | 断网审计要区分应用外呼与浏览器自身流量；断网后唯一隐性依赖是时钟（TOTP ±30s） | air-gap-audit.md | 2026-10-24 |
| [browser-smoke-session-rebuild.md](notes/browser-smoke-session-rebuild.md) | 浏览器冒烟：storageState 凭据与会话重建 | 雪花 ID 超安全整数会静默舍入；改密冒烟必须防真实提交（副作用=改库+删快照+拉黑）；会话重建走真实登录（captcha→SM4 加密 POST→解密响应） | ADV 顶栏「未知」修复复测 | 2026-11-25 |
| [b2a3-identity-header-signing-trap.md](notes/b2a3-identity-header-signing-trap.md) | 等保身份头签名守卫 | 服务间转发身份头必须同步补签 X-User-Ts/X-User-Sig，否则下游 fail-closed 守卫一律 401 | b2a3-identity-header-signing-trap.md | 2026-11-04 |
| [bi-dataset-conventions.md](notes/bi-dataset-conventions.md) | BI 数据集约定与创建机制 | 参数化 SQL 数据集字段回退读取+系统注入参数；Doris 丢子查询内无 LIMIT 的 ORDER BY；空窗口除零返回 NULL | home-stat-datasets.md | 2026-10-22 |
| [bi-materialized-doris-traps.md](notes/bi-materialized-doris-traps.md) | BI 大屏与 Doris 物化表陷阱总集 | 坑集中在 schema 位置对齐、连接池配置、公开页身份上下文、SM4 时代响应瘦身四处 | bi-materialized-doris-traps.md | 2026-10-26 |
| [branch-strategy-1x-2x.md](notes/branch-strategy-1x-2x.md) | v1 双线分支策略 | 双线合并方向单向（发布线→开发线），架构绑定分支，反向合并必须用户确认 | branch-strategy-1x-2x.md | 2026-10-26 |
| [compose-baseline-v2.md](notes/compose-baseline-v2.md) | v2 基础服务 Compose 编排 | .sql init 不展开环境变量必须用 .sh；profiles 隔离数据栈/监控；服务清单按根 POM 裁剪不照抄 V1 | ADV-125 | 2026-11-22 |
| [build-env-gotchas.md](notes/build-env-gotchas.md) | 构建环境陷阱 | Maven 镜像负缓存要 -U 强刷；.gitignore 的 memory/ 规则会误伤任意层级的源码目录 | build-env-gotchas.md | 2026-10-24 |
| [code-gen-tagging-convention.md](notes/code-gen-tagging-convention.md) | AI 生成代码标注约定 | AI 生成代码必须打 AI-GEN 标签含日期/动作/作者/说明，权威定义以仓库根文件为准 | code-gen-tagging-convention.md | 2026-11-04 |
| [core-modules-security-fix.md](notes/core-modules-security-fix.md) | 四核心模块安全加固 | 安全加固有大量静默失效陷阱：YAML 配置不生效、旧前缀不识别、密钥 setter 可被 Nacos 覆盖 | core-modules-security-fix.md | 2026-10-24 |
| [dashboard-timeout-rootcause.md](notes/dashboard-timeout-rootcause.md) | dashboard 超时根因链 | 浏览器报超时先对照网关日志；SM4 大响应 JS 解密阻塞主线程是超时真因；治本靠数据瘦身 | dashboard-timeout-rootcause.md | 2026-10-25 |
| [data-sync-architecture.md](notes/data-sync-architecture.md) | SeaTunnel CDC 同步链路关键坑 | CDC 管道稳定性全在调度与锁：线程池/分布式锁/server-id 防撞/时区，配置改动必须重启验证 | data-sync-architecture.md | 2026-10-22 |
| [dengbao-gap-review.md](notes/dengbao-gap-review.md) | 等保 2.0 三级差距整改 | 长期风险在配置写死宿主机地址与仓库默认口令残留，加固后必须全链路验证 | dengbao-gap-review.md | 2026-10-25 |
| [deploy-29-build-and-njet-traps.md](notes/deploy-29-build-and-njet-traps.md) | .29 部署链陷阱 | compose 无 build 段时 build 是静默空操作；bind mount 跟 inode 不跟路径，dist 绝不能 mv 交换 | deploy-29-build-and-njet-traps.md | 2026-10-30 |
| [device-org-scope.md](notes/device-org-scope.md) | 设备管理组织过滤 | 组织过滤靠前端展开 orgIds、分页参数是 page/size、跨库组织表真名是 sys_user.sys_dept | device-org-scope.md | 2026-10-22 |
| [dw-cdc-restart-and-guards.md](notes/dw-cdc-restart-and-guards.md) | 数据仓 CDC 同步重启护栏 | 批量重启三层防双作业：接管护栏+轮询 CAS+唯一 jobName 后缀；健康判据看 metrics 增长而非 RUNNING | dw-cdc-38-tasks-26.md | 2026-11-05 |
| [dw-idempotency-audit.md](notes/dw-idempotency-audit.md) | 数据仓幂等审查 | 幂等护栏必须用生产真实数据形状验证；修 bug 发布必须换新 tag；读取器冻结病与 Zeta restore 幻觉 | dw-idempotency-audit-20261105.md | 2026-11-05 |
| [integration-test-env.md](notes/integration-test-env.md) | 集成测试环境（Testcontainers） | Testcontainers ≥1.21.4+本地 mysql:8.4+禁 ryuk+surefire 注入密钥；tinyInt1isBit=false | integration-test-env.md | 2026-10-23 |
| [jira-assignee-default.md](notes/jira-assignee-default.md) | Jira 建单受托人默认规则 | ADV 建单/改单必须显式 assignee；用户未指定时默认指派给创建者本人（SPEC-TASK-MANAGEMENT-09） | Bean 会话明确指令（ADV-12-APPROVAL-20261121-TM09） | 2026-11-21 |
| [k26-doris-seatunnel-ops.md](notes/k26-doris-seatunnel-ops.md) | 26 环境运维 · Doris/SeaTunnel/MySQL | Doris hostNetwork 只需 firewalld 放行；REST 不可达多为 pod churn；CPU requests 满仓是排障总根因 | k26-doris-seatunnel-ops-20261105.md | 2026-11-05 |
| [k8s-kylin-offline-install.md](notes/k8s-kylin-offline-install.md) | K8s 麒麟 V10 离线安装 | kubeadm 麒麟离线安装十条实测坑：CNI conflist 劫持、僵尸沙箱、cgroup v1、镜像源陷阱 | k8s-kylin-offline-install.md | 2026-10-26 |
| [k8s-middleware-migration-playbook.md](notes/k8s-middleware-migration-playbook.md) | K8s 中间件+业务迁移操作手册 | 配置中心化三类例外留 manifest env；njet 必须 FQDN；大镜像落盘三段式；CM crash 期间 rollout 等自愈 | k8s-middleware-migration-20261026.md | 2026-11-04 |
| [kylin-xinchuan-images.md](notes/kylin-xinchuan-images.md) | 信创镜像方案（麒麟+Dragonwell） | 麒麟 rootfs 无 wget/shadow-utils，useradd 必须 -m；njet file caps 要 setcap -r；SM4 响应密文不是乱码 | kylin-xinchuan-images.md | 2026-11-04 |
| [log-mq-architecture.md](notes/log-mq-architecture.md) | 日志链路架构（MQ 生产/消费） | MQ 开关位置三处都查（nacos/compose env/静默降级）；哈希链审计写入必须全局串行 | log-mq-architecture.md | 2026-10-23 |
| [log-mq-format-mismatch.md](notes/log-mq-format-mismatch.md) | MQ 死信风暴复盘与告警节流 | MQ 契约改动两端同步；框架层转换失败绕过业务兜底直进死信；告警同源节流 | log-mq-format-mismatch.md | 2026-10-24 |
| [login-double-submit-and-timeout.md](notes/login-double-submit-and-timeout.md) | 登录排障（双重提交/超时假象） | 弹两次=回车双重提交+双 toast 叠加；服务端成功日志+客户端超时=慢 SQL 在成功日志之前 | login-enter-double-submit.md + login-timeout-26-cdc-window.md | 2026-11-05 |
| [micro-frontend-architecture.md](notes/micro-frontend-architecture.md) | 微前端体系（MF + Vite）落地模式 | MF 动态注册+路由契约+种子ID纪律；四坑与 dev type:'esm'；v2 增补 envDir 指向 web/ 保 SM4、守卫吐司风暴双保险、CDP 抓忙死循环 | micro-frontend-architecture.md + ADV-130 会话 | 2026-11-24 |
| [middleware-kylin-feasibility.md](notes/middleware-kylin-feasibility.md) | 中间件麒麟化（glibc 2.28）评估方法 | 麒麟V10=glibc2.28 同代可直接复用；Milvus rockylinux8 变体 COPY 方案；MySQL 升级不解决 glibc 问题 | middleware-kylin-feasibility.md | 2026-10-24 |
| [mlps-three-roles.md](notes/mlps-three-roles.md) | 等保三权分立角色模型 | 业务员/系统管理员/审计员职责定版与 Redis 权限缓存鉴权链路；关联一律按 code 不硬编码 ID | mlps-three-roles.md | 2026-10-23 |
| [opengauss-cdc-sync-29.md](notes/opengauss-cdc-sync-29.md) | OpenGauss CDC 同步修复全记录 | SeaTunnel 硬编码 MySQL-CDC 是根因；方言分发+slot 命名修复全通；pgjdbc 假阳性验证法是关键教训 | opengauss-cdc-sync-29.md | 2026-10-30 |
| [opengauss-migration-estimate.md](notes/opengauss-migration-estimate.md) | MySQL→openGauss 迁移评估方法 | 24~40 人天评估框架：扫描基线+方言雷点矩阵+Phase 0 兼容验证收窄 ±10% | opengauss-migration-estimate.md | 2026-10-24 |
| [perm-button-mapping.md](notes/perm-button-mapping.md) | 权限↔按钮映射与 403 弹窗治理 | 权限三处真相漂移陷阱；前端 hasApiAccess 门控必须带菜单兜底；显式 commit 纪律 | perm-button-mapping.md | 2026-10-25 |
| [remote-deploy-1-29.md](notes/remote-deploy-1-29.md) | 远程 Docker 环境部署排障 runbook | bind mount inode 铁律、JVM 内存三处同步、SM4 响应加密 OOM 根因链、Nacos 推送与取 token 法 | remote-deploy-1-29.md | 2026-10-26 |
| [sc2025-lb-webclient-trap.md](notes/sc2025-lb-webclient-trap.md) | Spring Cloud 2025.1 装配与配置陷阱 | WebClient.Builder 须自带 @LoadBalanced（5.x 行为变更）；SCG connect-timeout 是整数毫秒 | sc2025-lb-webclient-trap.md | 2026-10-24 |
| [sm4-etm-interop.md](notes/sm4-etm-interop.md) | SM4 完整性方案（CBC+HMAC-SM3 EtM） | MAC 输入必须是 hex 串 ASCII 字节（勿先解码）；前后端开关同步升降级；离线解密须 output:'array' | sm4-etm-interop.md | 2026-10-27 |
| [vqa-module-gap-audit-20261105.md](notes/vqa-module-gap-audit-20261105.md) | video-detection 建线与新模块接线审查 | 模块接线六项清单+并发模式+-am 打包纪律；新模块接线全缺是系统性缺口；状态 CAS、到期收敛、push 鉴权三类缺陷高频复现 | video-detection-service-module.md + vqa-module-gap-audit-20261105.md | 2026-11-05 |
| [jira-first-workflow.md](notes/jira-first-workflow.md) | Jira-first 工作流与 ADV MCP 参数 | 全员规则（TM10）+ 执行单元分类体系（13单元归口Epic+unit标签，2026-11-22）；v2 MCP 端点参数格式变更清单 | ADV-35/ADV-42/ADV-72 会话 | 2026-11-22 |
| [tech-debt-cleanup-batch-20261122.md](notes/tech-debt-cleanup-batch-20261122.md) | 技术债务清理批次方法论（ADV-116~119） | 文档标注→引用面核查→单点清理→状态标注闭环可复刻；并行收口线程会扫走工作区改动，主控补提交增量即可 | Bean 会话（ADV-116 统筹） | 2026-11-22 |
| [adv129-v1-fe-switch-permcodes.md](notes/adv129-v1-fe-switch-permcodes.md) | ADV-129 V1 前端切换与 permCodes 形状坑 | V2 登录响应 permCodes 在 LoginVO.user 里不在顶层（/auth/* 才在顶层）；MySQL 容器中文 SQL 必须走文件；Vite 改动后验证异常先重启 dev server | Bean 会话（ADV-129 五轮收口） | 2026-11-24 |
| [jira-backfill-and-git-commit-syntax.md](notes/jira-backfill-and-git-commit-syntax.md) | Jira 401 中断批量回补与 git 授权提交口径 | 401 恢复后先查产物再批量回写；add/commit/push/merge 常态授权、收尾必推 GitHub，-- 分隔加显式清单保留为习惯 | 2026-11-21~22 日终收口会话 | 2026-11-22 |
| [notion-fullbody-exception.md](notes/notion-fullbody-exception.md) | Notion 全文发布例外 | Bean 指定模块文档全文进 Notion 属用户指示例外，台账见 notion-sync | ADV-35 会话 | 2026-11-21 |
| [doc-three-way-split.md](notes/doc-three-way-split.md) | 文档三分法 | 需求/产品方案/技术方案三分离，三类职责与引用链规则 | ADV-41 会话 | 2026-11-21 |
| [lightweight-quick-ops.md](notes/lightweight-quick-ops.md) | 单点快指令轻流程 | 按指令体量配流程：快指令直接执行最小留痕，结构性变更才走完整流程 | Bean 反馈 | 2026-11-21 |
| [v1-docs-absorption-round2.md](notes/v1-docs-absorption-round2.md) | V1 吸收第二轮方法论 | 分区级判定会漏增量，逐份复核+引用链反查补盲区，提案→批准→落盘四位一体闭环 | ADV-27 会话 | 2026-11-21 |
| [notion-agent-docs-sync-lag.md](notes/notion-agent-docs-sync-lag.md) | Agent 文档同步滞后治理 | 外部文档同步纳入收尾检查单：diff 驱动补「外部页面同步+台账遗留清零」两问；mention 随改名自动更新、Jira 探测有真实副作用 | ADV-48 会话 | 2026-11-22 |
| [comment-baseline-v1-cleanup.md](notes/comment-baseline-v1-cleanup.md) | 注释基线清理（V1 迭代注释→V1.0） | 批量删整行 XML 标签会残留 <!-- > 非法注释；骨架比对需配真 parser 复核，行内标签逐处改写 | ADV-73 会话 | 2026-11-22 |
| [notion-mcp-oauth-and-transport-recovery.md](notes/notion-mcp-oauth-and-transport-recovery.md) | Notion MCP 登录与传输层故障处置 | OAuth 登录用 --no-browser 免 2 分钟回调窗口；Transport send error 属服务端瞬时中断约 30 分钟自愈，落台账等恢复后先抽验再补传 | ADV-105/106 会话 | 2026-11-22 |
| [sca-boot4-nacos-prefix-migration.md](notes/sca-boot4-nacos-prefix-migration.md) | SCA+Boot4 Nacos 前缀迁移 | config 侧前缀已迁 spring.nacos.* 而 discovery 侧仍用 spring.cloud.nacos.discovery.*，两侧不对称；NACOS_* 环境变量失效，凭据必须双前缀注入 | LOCAL-ADV-BOOT42（ADV-104）冒烟实测 | 2026-11-22 |
| [v1-live-db-export-over-chain.md](notes/v1-live-db-export-over-chain.md) | V1 迁移资产获取口径 | 结构/种子直接 mysqldump 真实库导出，迁移链反推仅交叉验证；Doris 表由同步自建不迁移 | ADV-78 dw/bi 迁移批次 | 2026-11-22 |
| [multi-agent-stall-monitoring.md](notes/multi-agent-stall-monitoring.md) | 多 agent 停滞监控与接管 | 滚动写入窗口判断空转，两轮零写入即中断接管；回合制 agent 需写入分批落盘与 HANDOFF 纪律 | ADV-78 dw/bi 迁移批次 | 2026-11-22 |
| [enterprise-hub-positioning.md](notes/enterprise-hub-positioning.md) | 项目定位（企业智能中枢） | ai-demo-v2 定位为企业智能中枢（Enterprise Intelligence Hub），六大能力：数据治理/数据分析/知识管理/AI 决策/智能监控/自动化执行；全 Agent 共享，唯一定义在根 AGENTS.md「项目定位」段 | Bean 2026-11-22 明确指令（LOCAL-20261122-POSITIONING） | 2026-11-22 |
| [v1-toolchain-integration-adv127.md](notes/v1-toolchain-integration-adv127.md) | V1 工具链整合（ADV-127） | 安全门禁三件套与 GitNexus 图谱已注册生效（23 工具/16 命令），AI 评审工具落 quality/ai/；Kodus/GitLab CI/EvoSuite/OCR 不移植；GitNexus 须便携 Node22+全局 dist 入口 | ADV-127 会话 | 2026-11-22 |
| [agent-tooling-output-traps-20261122.md](notes/agent-tooling-output-traps-20261122.md) | 主控会话工具链卡点 | exec 嵌套输出必须显式转发、PowerShell 变量会被 JSON 层吞、跨轮等待用当轮 cell id、内联转义地狱改走脚本落盘 | 2026-11-22 日终收口会话 | 2026-11-22 |
| [governance-hash-rotation-runbook.md](notes/governance-hash-rotation-runbook.md) | 治理哈希轮换 runbook | 改已批准资产必须同步轮换批准记录与 catalog 双处哈希（canonical UTF-8/LF，单级 previous）；批改禁用模糊定位、用行级精确匹配+次数断言；frontmatter/catalog/任务包版本三处同步，收尾以 verify 1850 全过为准 | 2026-11-28 规范治理三批次收口 | 2026-11-28 |
| [ones-migration-20261122.md（DEPRECATED，已改回 Jira + Notion）](notes/ones-migration-20261122.md（DEPRECATED，已改回 Jira + Notion）) | ONES 迁移（Jira/Notion → ONES） | 项目追踪与 Wiki 迁移 ONES（projectID=JVjXfvOqG2jpNYn4、spaceID=WpG1JNn6），类型口径大型工作+任务，13 单元大型工作 ADV-1~13 作归口父单（不使用模块）；Jira 历史 54 工单已原样迁入；Wiki 终版=需求/产品文档 V1.0.1（终版）各一份（3FMZaWGz/XkodhuiD，REQ-01~28/US-01~32/ACC 62 条，9 条拍板沿用 v1），V1.0 及坏页 12+ 张待 UI 清理；ADV-81~90+ADV-72 锚点已全部换新编号（复检 11/11 PASS）；ONES Wiki 渲染规则：create_page 表格必须带 |---| 分隔行、回读会省略分隔行、相邻文本行需空行分隔 | Bean 会话明确指令（ADV-14/ADV-17/ADV-72/分区收敛/地图修正 2026-11-23） | 2026-11-23 |
| [ones-figma-full-connection.md（ONES 部分 DEPRECATED，Figma 仍有效）](notes/ones-figma-full-connection.md（ONES 部分 DEPRECATED，Figma 仍有效）) | ONES/Figma 全连接口径 | 需求单+迭代记录（TM-12）、bug入ONES监管（TM-13）、全员可读ONES与Figma；契约3.4.0+13单元同步 | Bean 会话（LOCAL-20261123-ONES-FIGMA） | 2026-11-23 |
| [b5-cdc-materialized-exec-env-20261123.md](notes/b5-cdc-materialized-exec-env-20261123.md) | B5 CDC/物化执行环境与 harness 陷阱 | Doris root@localhost 带密码而 root@% 空密码的双账号陷阱；V2 物化链硬编码 V1 种子数据源 ID 需补种+DatasourceSecretMigration 自动加密；DESCRIBE 多行解析与批次终态 precheck 两大脚本范式 | B5 执行批次（LOCAL-20261122-TEST-EXEC-B5） | 2026-11-23 |
| [figma-system-ui-fix-20261123.md](notes/figma-system-ui-fix-20261123.md) | Figma 系统管理/日志/数据仓库/告警管理视觉升级批次 | 批量视觉治理先小样本验证再全量；旧主题色按语义与节点类型分流，弹窗加宽需先修 FILL 与 overflow，标签/分页/占位符统一 token | Bean 会话（ADV-103/104） | 2026-11-23 |
| [dw-figma-selfcheck-element-plus-traps.md](notes/dw-figma-selfcheck-element-plus-traps.md) | 数据仓库 Figma 自校与 Element Plus 陷阱 | 固定列 sticky!important 需同等优先级覆盖，列宽>容器时被钳制盖首列；自校度量/截图工作流与端口归属核对要点；shell padding 32→24 属跨域依赖 | ADV-110 会话 | 2026-11-24 |
| [ui-polish-adv122-20261124.md](notes/ui-polish-adv122-20261124.md) | UI 收口批次（StatusTag/首页缩略图/内容区 padding） | 胶囊口径 h24/r4/px9 无圆点、紧凑 h20/px7；shell 默认 32、/warehouse 路由类覆盖 24；首页缩略图用 /overview.kpis 驱动 SVG 迷你柱，柱高 log 归一化可对拍 | ADV-122 会话（ui_polish） | 2026-11-24 |
| [monitor-api-contract-alignment-20261124.md](notes/monitor-api-contract-alignment-20261124.md) | monitor-service 前端契约对齐 | URL 去 ID 后方法不统一要按 Controller 核（alert-event page/unread 是 GET）；toggle 传 Boolean、batch-delete/export 传 List<Long>；导出文件名用 transformResponse 回带 Content-Disposition；log/page ruleId 必填无规则时不发请求 | ADV-127 会话（vue_developer） | 2026-11-24 |
| [adv131-132-remove-meeting-components-20261125.md](notes/adv131-132-remove-meeting-components-20261125.md) | BI看板移除会议/终端/会议室/MCU组件与会议看板 | 组件链三处同删（编辑器/ComponentBlock/组件文件）；会议看板整链=前端整页+路由+API+后端7类+两份SQL种子3记录+绑定14条；本地库已初始化的菜单需 mysqldump 备份后手工 DELETE 同口径清理 | ADV-131/132 会话（主控+vue_dev+java_dev） | 2026-11-25 |
| [adv136-v1-sync-and-project-rebrand-20261125.md](notes/adv136-v1-sync-and-project-rebrand-20261125.md) | V1数据迁移与系统配置项目化 | 数据仓清空流程（停服务→备份→TRUNCATE 14表→重启）；V1→V2 迁移 --ignore-table 与 monitor --complete-insert 口径；perm_type=0 才是页面菜单根因；mysqldump 超长行用 PowerShell IO.File 替换；摘要声称的落盘必须 rg 复核 | ADV-136 会话（主控） | 2026-11-25 |
| [kb-service-phase0.md](notes/kb-service-phase0.md) | kb-service Phase 0 微服务落地 | api/kb-service(8092) 接入网关(/api/kb/**)与 Nacos；Flyway 共库必须设独立 table 与 baseline-version=0；deleted=id 唯一键；网关剥离 X-Tenant-Id/X-Acl-Roles | ADV-128~132 会话 | 2026-11-27 |
| [daily-dev-graph-and-tiered-quality.md](notes/daily-dev-graph-and-tiered-quality.md) | 日常开发代码图谱定位与分级质量检查 | 日常优先用 GitNexus 图谱定位符号/影响面，配合 `quality:quick`（增量 ~5-43s）/ `quality:standard` / `quality:all` 分级检查；`post-commit` 自动同步图谱，SBOM 迁至 GitHub Actions | Bean 会话 | 2026-11-27 |
| [antigravity-codex-sync-20261128.md](notes/antigravity-codex-sync-20261128.md) | Codex-Antigravity 双工具软链与共享记忆 | 双工具通过 Junction/SymbolicLink 共享 skills/MCP/全局记忆，单一事实源分别是 .gemini skills、.agents/AGENTS.md、仓库 .agent/skills；软链创建唯一可行路径是 WMI 服务进程 mklink | Bean 会话（LOCAL-ADV-140 20261128） | 2026-11-28 |

## archive/v1/（环境类原样保留 3 篇）

| 笔记 | 主题 | 最后验证 |
| --- | --- | --- |
| [deploy-20261024-interrupted.md](archive/v1/deploy-20261024-interrupted.md) | 中断部署恢复 runbook | 2026-10-24 |
| [k26-connections-and-secrets.md](archive/v1/k26-connections-and-secrets.md) | 26 环境 K8s 连接与凭据结构（凭据值已抹除） | 2026-11-04 |
| [server-192-168-1-26-kylin.md](archive/v1/server-192-168-1-26-kylin.md) | .26 麒麟部署目标机实态（root 密码已抹除） | 2026-10-26 |

## 写入纪律

- 任务收尾新增经验：写 `memory/notes/<topic>.md`（四段：现状/根因/结论/复用条件，头部元数据 topic/conclusion/source/last_verified/class）并在本表追加一行；追加不覆盖他人条目，主控负责去重与一致性。
- Hook 白名单仅放行 `memory/` 目录整体；密钥正则与删除禁令继续生效。
