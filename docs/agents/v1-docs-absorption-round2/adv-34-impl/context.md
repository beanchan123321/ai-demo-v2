# ADV-34-impl 执行上下文（模板候选包落地）

- 日期：2026-11-21；执行单元：/root/adv34_impl_templates；执行模式：STANDARD。
- 上游依据：Bean 于 2026-11-21 批准「挂起的事全同意，执行」（ADV-34 模板候选包全部落地）；候选清单见 docs/agents/v1-docs-absorption-round2/adv-34/candidates.md，逐份判定见同目录 disposition.md。

## 目标（goal）

将候选包中 10 份 v1 模板本地化改写后落 docs/templates/（目录为本次新建）；保留 v1 章节结构与检查项骨架，剥离全部 v1 环境绑定（26/29 服务器、EasyVQD、video_detection、SM4、麒麟/openEuler、Doris 等），条款引用全部换 v2 已生效规范（SPEC-*），引用不确定处写「批准生效后对齐」并以 TODO 标记（仅威胁建模与 PRD 两处必要标记）。

## 验收标准（AC）

1. docs/templates/ 恰好 10 份模板，文件名与候选包「改写后入库」清单一致（THREAT-MODELING / PM-RELEASE-CHECKLIST / DBA-CHANGE-REVIEW / ADR / DELIVERY / BUG-REPORT / TEST-CASE / PRD / DESIGN / BA-REQUIREMENT-SPEC 各 -TEMPLATE.md）；PRIVATE_DELIVERY_HANDOVER 与 UX_DESIGN_REVIEW 不落盘。
2. 每份头部保留「模板适用」说明行；全部中文。
3. 模板内无 v1 环境绑定残留（以关键词扫描自证，见 DELIVERY.md 自检记录）；环境类字段改为通用占位（如 <目标环境>）。
4. DELIVERY 模板 23 项清单按 v2 工具链重排：Sonar、Stylelint（npm run lint:css）、ESLint、Snyk 依赖、Trivy 镜像、JaCoCo 1% 下限、CycloneDX SBOM、ArchUnit（架构红线以 SPEC-SYSTEM-ARCHITECTURE-08 表述）。
5. 写域仅限 docs/templates/ 与 docs/agents/v1-docs-absorption-round2/adv-34-impl/；不改 docs/standards/**、不改 adv-34/、不动 catalog/index/approvals、不做 git 操作、不写 memory/、不操作 Jira。
6. DELIVERY.md 含逐份改写说明、引用对齐清单、SHA256 清单（Get-FileHash 原始输出）与 verify 自测记录（退出码）。

## 输入清单（均已读取）

- docs/agents/v1-docs-absorption-round2/adv-34/candidates.md、disposition.md（候选与本地化要点）
- docs/agents/v1-docs-absorption-round2/adv-31/disposition.md 第 4 节（威胁建模模板要点）
- AGENTS.md、docs/quality/DECISIONS.md（工具链口径：D-01 Stylelint、D-02 Snyk/Trivy 分工、JaCoCo 1%、SBOM、ArchUnit）
- v1 只读源：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/templates/ 10 份（逐份读取）
- v2 条款号来源：docs/standards/ 各规范条款表（逐份抽取，详见 DELIVERY.md 引用对齐清单）

## 边界与不做的事

- 不迁移 2 份（PRIVATE_DELIVERY_HANDOVER：v2 无私有化交付阶段；UX_DESIGN_REVIEW：交互走查已由 SPEC-INTERACTION-STATE-FEEDBACK 承载，如需走查单按该规范重写，另行走查任务）。
- 业务规则登记规范（v1 BIZ-*，C1 候选）未批准，PRD 模板对应节以 TODO 标记「批准生效后对齐」，不伪造条款号。
- 威胁建模模板按 ADV-31 建议引用 SPEC-SECURITY-GOVERNANCE-01（提案 ADV-31-SC-001，批准生效后对齐），并以 TODO 标记。

