# ADV-34 逐份判定：v1 templates 12 份

判定口径：直接搬入（原文可复用）/ 本地化改写（结构有通用价值，引用与环境绑定需改）/ 不迁移（v2 阶段不适用或价值不足）。

## 1. 逐份判定表

| # | v1 模板 | 判定 | 理由与本地化要点 |
| --- | --- | --- | --- |
| 1 | ADR_TEMPLATE.md | 本地化改写 | 决策表结构通用，v2 无对应模板。改写点：v1 条款引用（MIG-01）换 v2 提案 SPEC-ARCH-INTEGRATION-GOVERNANCE（ADV-28-SC-001，批准后生效）；「Nacos/Compose 配置」改 v2 部署形态；技术债台账引用 v2 实际载体。 |
| 2 | BA_REQUIREMENT_SPEC_TEMPLATE.md | 本地化改写 | 泳道图/术语词典/状态机/NFR 四段结构完整，是 product 域缺失的前置分析资产。改写点：依据引用（15-domain-engineering BA-01/DDD-01/BA-04）换 v2 product 域规范或并入 C1 候选（口径登记模式）落地后的条款；RBP 权限边界列改 v2 权限规范引用。 |
| 3 | BUG_REPORT_TEMPLATE.md | 本地化改写 | 「接收者无需追问即可复现」的证据口径（截图/响应信封/traceId/时间上下文）与三态收尾动作直接可用。改写点：环境枚举「26/29」换 v2 环境命名；INC-*/TSB-* 排障引用换 v2 事故模式（SC-004 OB-07）；SM4 开关等 v1 专有配置剥离。 |
| 4 | DBA_CHANGE_REVIEW_TEMPLATE.md | 本地化改写 | 变更分级（L1/L2/L3）、正向+回滚脚本四件套、EXPLAIN 审查、MDL 防护检查项与 SPEC-DBA-OPERATIONS（已生效）同源，是其实操载体。改写点：具体表名/IP（video_detection、29 演练库）剥离为占位；Jackson3Config 引用换 v2 技术栈等价物；条款号对齐已生效 DBA 规则编号。 |
| 5 | DELIVERY_TEMPLATE.md | 本地化改写 | 9 节交付报告 + 23 项三态清单是 v2 交付验收（SPEC-DELIVERY-ACCEPTANCE）最贴合的落地载体，证据纪律（无证据不勾选）直接沿用。改写点：门禁清单按 v2 实际工具链重排（Sonar→v2 quality gates、Semgrep→v2 安全扫描组合）；「AGENTS.md 同步」改 v2 文档同步规范；覆盖率引用 JaCoCo 1% 门禁口径更新。 |
| 6 | DESIGN_TEMPLATE.md | 本地化改写 | 章节（现状约束/方案/备选/DB 配置/影响面/测试计划/上线/遗留）结构通用。改写点：条款引用全部换 v2（ARC-*/JAVA-*/VUE-* 等 v1 码不存在）；GitNexus impact 引用换 v2 实际影响分析方法；数据库四件套对齐 SPEC-DBA-OPERATIONS。 |
| 7 | PM_RELEASE_CHECKLIST_TEMPLATE.md | 本地化改写 | Go/No-Go 门禁矩阵（质量/前端/安全/DBA/配置/回滚/文档七类）与 ADV-32-SC-001 放行门禁规则（RCM-04→提案）互为配套。改写点：26/29 目标环境换 v2 环境枚举；GW-SEC/SBOM+Trivy 等工具组合按 v2 quality.yml 实际门禁重写；AGENTS.md 同步项换 v2 文档规范。 |
| 8 | PRD_TEMPLATE.md | 本地化改写 | 背景/用户故事/范围/业务规则/交互/数据接口/验收/风险八段结构完整，Out of Scope 显式排除是良好实践。改写点：BIZ-* 引用换 v2 业务规则登记（C1 候选落地后）；权限码格式与 UXP/STA 引用换 v2 交互规范（SPEC-INTERACTION-STATE-FEEDBACK 已生效）；ACC-02 三视角验收对齐 v2 验收规范。 |
| 9 | PRIVATE_DELIVERY_HANDOVER_TEMPLATE.md | 不迁移 | 私有化现场交付场景（客户内网、离线包、麒麟/openEuler、现场强随机口令）在 v2 当前 Docker Compose 单环境阶段不适用；FDL-04 场景 v2 未规划。触发条件：v2 进入私有化交付阶段时按需重写。 |
| 10 | TEST_CASE_TEMPLATE.md | 本地化改写 | 用例表结构、分类建议（正常/边界/异常/权限/并发/回归）、三视角与 API 造数纪律（禁 DB 直插）直接可用。改写点：TST-*/UXP-*/FE-* 条款引用换 v2 testing 域规范；执行环境「26/29」换 v2 环境命名；JUnit/Vitest/Playwright 组合与 v2 技术栈核对（Playwright 已在 v2 质量基线）。 |
| 11 | THREAT_MODELING_TEMPLATE.md | 本地化改写（采纳 ADV-31 建议） | ADV-31 评估与主控核对一致：STRIDE 六维排查表 + 残余风险二态结论结构通用，是 ADV-31-SC-001（SPEC-SECURITY-GOVERNANCE）SGO-01 的实操载体。本地化要点确认：剥离 easyvqd 回调示例；v1 条款码（COD-*/PRJ-*/RBP-* 等）换 v2 security 域规范引用；增加 AI/提示词管线提示行；放行结论二态对齐 CONTRACT 例外批准口径。 |
| 12 | UX_DESIGN_REVIEW_TEMPLATE.md | 不迁移（备选：本地化改写） | 走查清单（IA/WFX/VIX/STA）与 v1 03-interaction 规范强耦合，逐条对应 v1 条款码；v2 交互条款已由 SPEC-INTERACTION-STATE-FEEDBACK 承载，清单作为评审 checklist 的独立性有限。若 Bean 判定需要 UI 走查单，建议基于已生效 ISF 规则重写而非迁移本表；默认不迁移。 |

小计：本地化改写 10、不迁移 2、直接搬入 0。

## 2. 候选包优先级建议

1. 第一批（与已生效/在审规范配套）：THREAT_MODELING（配 ADV-31-SC-001）、PM_RELEASE_CHECKLIST（配 ADV-32-SC-001）、DBA_CHANGE_REVIEW（配已生效 SPEC-DBA-OPERATIONS）、ADR（配 ADV-28-SC-001）；
2. 第二批（独立通用资产）：DELIVERY（23 项清单需按 v2 门禁重排，工作量最大）、BUG_REPORT、TEST_CASE、PRD、DESIGN、BA_REQUIREMENT_SPEC；
3. 不迁移：PRIVATE_DELIVERY_HANDOVER、UX_DESIGN_REVIEW（除非 Bean 要求 UI 走查单）。

## 3. 落地约束（批准后执行）

- 落地位置 docs/templates/（当前不存在，批准后创建）；命名沿用 v1 大写下划线风格；
- 每份模板头部保留「模板适用」并引用 v2 生效规范条款号；禁止保留 v1 服务器/业务表名/实例名；
- 由唯一写者执行迁移，随批准记录登记文件 SHA256；ADV-32 遗留的「v1 发版清单模板」即 PM_RELEASE_CHECKLIST，一并归口本单候选包。

## 4. 自测记录

py -3 .agents/tools/verify_agents.py 退出码 1（1614 项、10 项失败）：失败项全部归属他人进行中的未提交改动（standards README/catalog/index、orchestration 两份细则、.agents/tools/validate_design.py 及 STD-ORCHESTRATION 相关摘要），无一项涉及本单目录；本单 3 份新文件链接校验通过。详细失败清单见 context.md 自测记录。

## 5. 交叉发现：未覆盖分区登记

| 分区 | 未覆盖文件 | 建议归属 |
| --- | --- | --- |
| 08-devops 其余 | CI_CD.md、DEPLOYMENT.md、DOCKER_K8S.md | devops/deployment 域补判（第一轮 SC-004 只吸收了 MONITORING/INCIDENT） |
| 15-domain-engineering | BUSINESS_ANALYSIS.md、DOMAIN_MODELING.md、RBAC_AND_DATA_PERMISSION.md | product/security 域补判（完全未覆盖） |
| 17-delivery 其余 | FIELD_DELIVERY_AND_PRIVATE_DEPLOY.md、TECHNICAL_WRITING_AND_API_DOCS.md | orchestration/documentation 域补判 |

合计 10 份；建议主控建 Jira 任务（挂 ADV-27）补齐判定，避免模板引用链指向未盘点资产。
