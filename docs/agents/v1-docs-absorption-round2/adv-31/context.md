# ADV-31 任务包：v1 SECOPS 威胁建模流程与模板复核

- 日期：2026-11-21；执行单元：/root/adv31_secops_threatmodel（security_engineer 执行单元，本实例）；execution_mode：STANDARD（逐份复核 + 1 份 DRAFT 提案 + 模板迁移评估，产物限定单目录，无业务实现改动）。
- 父任务：ADV-27（Epic「V1 文档全面吸收（第二轮）」）；本单：ADV-31 安全方向补充吸收（v1 SECOPS 威胁建模）。
- 规范依据：docs/agents/STANDARDS-CHANGE.md（只提案不直改）、agents/CONTRACT.md §0/§5/§7（STANDARD 模式、标准准入、作者自测）。

## goal

对 v1 仓库 docs/17-delivery-and-enablement/SECOPS 相关文件逐份复核（实际为单份 SOP 文档及其配套威胁建模模板），给出逐份去向判定、理由与条款编号；确认与已生效 SPEC-CODE-SECURITY（15 条）、SPEC-PROJECT-SECURITY（16 条）的增量边界；若存在真实增量，按 STANDARDS-CHANGE 九项结构起草 security 域 DRAFT 提案；单独评估威胁建模模板是否建议经 Bean 批准后搬入 docs/templates（只评估与本地化改写建议，不实际落 docs/templates）。

## AC

- AC-1：输入源逐份判定（去向 + 理由 + 条款编号 SOP-01/02/03）落 disposition.md；明确 v1 分区名 SECOPS 与实际文件名 SECOPS_AND_THREAT_MODELING.md 的对应关系。
- AC-2：与 docs/standards/security/ 全部 7 份细则（含已生效 SPEC-CODE-SECURITY、SPEC-PROJECT-SECURITY）逐份核对交叠，增量边界逐条对照，无凭印象判定。
- AC-3：真实增量以 DRAFT 提案（提案头 + 九项结构候选正文完整）落本目录，security 域归属；不修改任何 APPROVED 规范正文。
- AC-4：v1 环境绑定（国网/等保送测口径、EasyVQD、admin 后台、具体中间件清单等）剥离或显式标注为不迁移，保留可迁移安全工程规则；事故/待办背景压缩为一句话注记。
- AC-5：威胁建模模板迁移建议落 disposition.md 专节（推荐结论 + 理由 + 本地化改写要点），不实际创建 docs/templates/ 下文件。
- AC-6：不做 git 写操作、不删除文件、不触碰本目录以外的他人文件；py -3 .agents/tools/verify_agents.py 通过（只读校验，退出码与结论记录于 disposition.md）。

## 输入摘要

- 源分区（v1，严格只读）：docs/17-delivery-and-enablement/SECOPS 对应实际文件 SECOPS_AND_THREAT_MODELING.md（SOP-01~03，共 3 条）；配套模板 docs/templates/THREAT_MODELING_TEMPLATE.md（随 SOP-01 准入条款一并复核）。
- 分区级基线（docs/agents/v1-docs-absorption/README.md 第 2 节）：17-delivery-and-enablement/SECOPS 判「C：威胁建模流程与模板；待决 C 级候选；后续可为 security 域补提案」。
- v2 对照规范（APPROVED，全量抽读）：SPEC-CODE-SECURITY（15 条）、SPEC-PROJECT-SECURITY（16 条）、SPEC-SECURE-DEVELOPMENT（8 条）、SPEC-AUTHORIZATION（8 条）、SPEC-DATA-SECURITY（8 条）、SPEC-DEPENDENCY-SECURITY（8 条）、SPEC-SECURITY-TESTING（8 条）。
- 路由与流程：docs/workflows/security-audit.md 第 4/5 步（分诊、复测、例外统一审）与输出文件约定 docs/security/<task>/{threat-model,findings,retest}.md；registry security_engineer 写域含 docs/security/**、security/**、docs/standards/security/**（agents/registry.json）。
- 工作区：git status 存在他人进行中改动（.codex/hooks、adv-25、jira-sync、ADV-16-EXPSYNC 等），本单全部产物限定在 docs/agents/v1-docs-absorption-round2/adv-31/；主控的 docs/agents/v1-docs-absorption-round2/context.md 未触碰。

## 执行记录

- 2026-11-21：逐份读取 v1 SECOPS_AND_THREAT_MODELING.md 与 THREAT_MODELING_TEMPLATE.md；对照 security 域 7 份规范与 security-audit workflow 核对交叠；产出 disposition.md 与 DRAFT 提案 ADV-31-SC-001；verify_agents.py 退出码与结论见 disposition.md 自测记录。

## 未决点

1. 提案编号 ADV-31-SC-001 为本单暂定编号，最终编号与目录登记由主控统一去重（ADV-28~34 并行提案可能产生同类编号）。
2. SOP-03 四步应急中的仓库历史清理强绑 Git 写操作，v2 禁令下必须改写为「授权后执行」边界；若 Bean 认为操作细节属 git 权限口径管理，该句可退化为引用 git_authorization 机制。
3. 提案批准仍需域 owner 复核与 Bean 批准，方可写入 docs/standards/security/ 并更新 catalog/index/批准记录。
