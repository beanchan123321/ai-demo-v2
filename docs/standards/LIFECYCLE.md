# 规范生命周期与本批批准

状态流转 DRAFT → REVIEW → APPROVED → DEPRECATED；REVIEW 可退回DRAFT。APPROVED的实质修改建立新DRAFT版本，旧正式版在替代批准前继续生效，不静默改正文或只改摘要。

本批59份细则与17份总则已由Bean明确批准并要求立即生效，版本1.0.0；2026-11-21 扩展批准新增6份细则、data-warehouse领域总则与 data_engineer 执行单元（共65细则/18总则/13单元）；同日数据字典治理批准新增 SPEC-DATA-DICTIONARY（共66细则），批准并入 ADV-12-approved.json，扩展原文留档见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json。同日设计缺口收编批准新增 SPEC-UI-PAGE-PATTERNS/SPEC-UI-TABLE/SPEC-UI-ACCESSIBILITY（共69细则），批准并入 ADV-12-approved.json，扩展原文留档见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json。[批准记录](../agents/approvals/ADV-12-approved.json)记录真实会话来源、范围、原阶段、内容SHA256和适用边界。批准并不代表所有业务能力已经实测。

任何Agent均可成为任意领域的改进来源：在自身获准报告目录提出proposal，包含现行规则、实际问题证据、完整建议、正反例、执行/验证和迁移影响。领域owner协调，主控指定唯一正文写者，受影响者与独立者复核，Bean或指定审批人统一批准。提案权不等于他域文件写权。

审批记录必须有approved_by、真实source、approved_at、scope、最终sha256、前状态与影响；时间为本地记录时间，用户发言原始时间未知时明确注明。index/catalog与正文id/status/version/owner一致；摘要不匹配则旧批准不适用当前内容。未经授权不能自行制造批准或扩大批准范围。

缺规范须实际生成九项内容和可执行示例，不只建议；需变更架构/技术栈或正式门禁时依对应批准流程。DEPRECATED保留替代ID/版本、原因、影响与迁移期限，不静默删除。规范异常统一走[改进流程](../agents/STANDARDS-CHANGE.md)。

