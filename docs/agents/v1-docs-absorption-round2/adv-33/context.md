# 任务上下文：ADV-33 参考分区逐份复核（v1 docs 第二轮收尾）

- goal：逐份复核 v1 docs 剩余参考分区（00-governance、01-product、04-frontend、05-backend、07-quality-security、09-ai-development、10-knowledge-base、11-quality-platform，共 49 份），逐份判定吸收/仍参考/不迁移并给出与 v2 现有规范的对照理由；有真实增量的条款登记候选清单（标注建议归属领域与承接方式：并入后续提案或复核时顺手吸收），不直接起草完整规范提案；BUSINESS_RULES 口径登记模式完成专项复核。
- 任务：ADV-33；本轮为 v1 docs 吸收评估第二轮（round2）之一，与 ADV-28~32 提案单并行。本单产出判定与候选，提案立项由主控汇总转记后走 docs/agents/STANDARDS-CHANGE.md 统一流程。
- AC：
  1. 上述 8 个分区全部逐份判定（吸收/仍参考/不迁移），理由与 v2 现有规范对照可追溯；
  2. disposition.md 按分区组织逐份判定表并给出每分区小计；候选条款登记说明增量内容、建议归属领域与承接方式；
  3. BUSINESS_RULES 口径登记模式专项复核结论写入 disposition.md 01-product 节；
  4. 全部交付落在 docs/agents/v1-docs-absorption-round2/adv-33/，不触碰他人目录；v2 APPROVED 规范不修改；v1 仓库只读；无 git 写操作；不删文件；不创建/修改 Jira 单；
  5. 自测 py -3 .agents/tools/verify_agents.py，如实记录退出码与失败项归属。
- 输入摘要：v1 docs 八个分区共 49 份（00-governance 5、01-product 3、04-frontend 11、05-backend 5、07-quality-security 6（PERFORMANCE_TEST 归 ADV-30）、09-ai-development 4、10-knowledge-base 3、11-quality-platform 12）；v2 对照基线：docs/standards/catalog.json + index.json、各域 STANDARD.md 与细则（product/frontend/responsive/backend/testing/documentation/orchestration/security/deployment），第一轮 README.md 第 2 节判定，以及已落提案 SC-001~004、ADV-28-SC-001（AIG 15 条）、ADV-29 3 份、ADV-30-SC-001（SPEC-PERFORMANCE-TESTING）、ADV-31-SC-001、ADV-32-SC-001（RC 6 条）。
- 执行模式：STANDARD。
- 写者：本任务包执行单元（写域仅 docs/agents/v1-docs-absorption-round2/adv-33/）。
- 未决点：候选 C1~C7 的最终立项与归属由主控汇总转记（C1→product_manager、C2→ui_ux_designer、C3→vue_developer、C4/C5→java_developer、C6→main_orchestrator、C7→code_reviewer）；C3~C5 依赖 v2 前端应用建立或 spring-boot-development 增补场景；C6 暂缓至多人协作场景；C7 保留仍参考状态。

