# 任务上下文：v1 docs 吸收评估与规范提案

- goal：盘点 v1（IdeaProjects4/ai-demo，只读）docs 资产，判定对 v2 Agent 规范体系的吸收价值，产出规范改进提案与新增 Agent 建议。
- 任务：ADV-12 延续工作；提案走 docs/agents/STANDARDS-CHANGE.md 统一流程，本轮全部为 DRAFT，不产生批准事实。
- AC：
  1. v1 docs 18 个分区全部给出去向判定（吸收/参考/不迁移/挂起）与理由；
  2. 至少 4 份规范提案按 STANDARDS-CHANGE.md 提案格式落盘，含完整候选正文（九项结构）；
  3. 数据仓库/BI/Doris 方向按 Bean 2026-11-20 口径（后期要用、可迁移）列为最高优先；
  4. 新增 Agent 建议附理由、写域与实施前提，不自行创建新 Agent 配置；
  5. py -3 .agents/tools/verify_agents.py 通过。
- 输入摘要：v1 docs 18 分区约 100 份文档（含条款化规范与事故沉淀）；v2 docs/standards 为 22 领域 59 细则与 17 总则（APPROVED，ADV-12 批准记录绑定）；agents/registry.json 12 单元写域与规范映射。
- 关键约束：v2 已批准规范不得直接修改；吸收只能以新 DRAFT 提案进入评审；v1 仓库只读；剥离 v1 环境绑定（26/29 服务器、EasyVQD、Doris 静态 IP、具体表名），保留可迁移工程规则。
- 写者：main_orchestrator（写域 docs/agents/**）。目标环境：本仓库文档资产，不涉业务代码。
- 未决点：无。Bean 已在本会话批准全部提案与新增 data_engineer 并要求立即生效；performance/威胁建模/发布管理 3 个 C 级候选暂不立提案。
- 本轮适用验证：py -3 .agents/tools/verify_agents.py 最终结果 1514 项检查 0 失败（PASS）。批准落地范围：6 份新规范（code-security、project-security、dba-operations、interaction-state-feedback、data-warehouse、observability-operations）、data-warehouse 新领域总则、安全面资产（gw-sec-compliance-matrix.xlsx 源文件、deps-baseline.csv、README、v1 速查版）、data_engineer 第 13 单元（toml/runbook/plan/registry/AGENT-MATRIX/CONTRACT/ACTIVATION）；catalog 1.1.0（65 specs、544 rules、18 domains）；批准记录 ADV-12-approved.json 更新至 194 项资产摘要。无业务实现改动，不运行 Maven/服务/浏览器/扫描/部署。
