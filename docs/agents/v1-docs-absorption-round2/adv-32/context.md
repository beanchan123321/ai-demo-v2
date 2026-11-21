# 任务上下文：ADV-32 发布与配置管理方向吸收（v1 16-project-and-delivery 复核）

- goal：逐份复核 v1 docs/16-project-and-delivery 分区 3 份文档，判定对 v2 orchestration 域的吸收价值；若增量成立，起草 orchestration 域 DRAFT 提案，补 v2 发布与配置管理规则空洞。
- 任务：ADV-32；本轮为 v1 docs 吸收评估第二轮（round2）之一。提案走 docs/agents/STANDARDS-CHANGE.md 统一流程，仅 DRAFT，不产生批准事实。
- AC：
  1. v1 16-project-and-delivery 3 份文档逐份判定（吸收/仍参考/不迁移），理由与 v2 orchestration 域现有细则对照可追溯；
  2. 增量成立时落 1 份 DRAFT 提案（提案头 + 九项完整结构），发布与配置管理规则剥离 v1 环境绑定（服务器编号、具体流水线地址、具体业务系统名）；
  3. 全部交付落在 docs/agents/v1-docs-absorption-round2/adv-32/，不触碰他人目录（adv-28/29/30/31 及主控 context.md）；
  4. v2 已批准规范一律不修改；不删文件；无 git 写操作；不创建/修改 Jira 单；
  5. 自测 py -3 .agents/tools/verify_agents.py，如实记录退出码与失败项归属。
- 输入摘要：v1 docs/16-project-and-delivery 共 3 份（PRODUCT_DISCOVERY_AND_DESIGN.md PD-01~04、PROJECT_MANAGEMENT.md PM-01~04、RELEASE_AND_CONFIG_MANAGEMENT.md RCM-01~04，均为 v1.0 · 2026-11-18 条款化规范）；v2 docs/standards/orchestration 4 份细则（agent-dispatch 8 条、task-management 9 条、workflow-management 8 条、delivery-acceptance 8 条）+ STANDARD 总则 + routing-matrix；关联域对照：deployment 6 份（含 environment-config、deployment）、product 4 份细则 + 总则、security 8 份（含 dependency-security）。第一轮 README.md 第 2 节判定：16-project-and-delivery 为 C 级候选（发布与配置管理有增量）。
- 执行模式：STANDARD。
- 写者：本任务包执行单元（写域仅 docs/agents/v1-docs-absorption-round2/adv-32/）。
- 未决点：PM-04 引用的 v1 发版清单模板（templates/PM_RELEASE_CHECKLIST_TEMPLATE.md）是否随提案批准迁入 docs/templates/，待主控与后续模板迁移任务决定；配置基线登记载体（当前无独立 CM 台账文件）待批准后由 owner 落地。
