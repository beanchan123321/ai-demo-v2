---
id: SPEC-DOCUMENTATION-VERSIONING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: tech_writer
---

# 文档版本规范

规划对象：Documentation；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

文档/规范版本、批准和替代关系。触发：条款变化、审批、废弃或同步。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现行版本、变更需求、影响和批准来源。

输出：版本元数据、变更记录及迁移说明。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-VERSIONING-01 | MUST | 规范具id/version/status/owner，目录元数据与正文一致 | 自动核对frontmatter和catalog |
| SPEC-DOCUMENTATION-VERSIONING-02 | MUST | 生命周期DRAFT→REVIEW→APPROVED→DEPRECATED，内容完成与批准分开 | 无批准不能APPROVED |
| SPEC-DOCUMENTATION-VERSIONING-03 | MUST | 批准含人、日期、来源、范围，不允许Agent编造审批 | 审批来源可追踪 |
| SPEC-DOCUMENTATION-VERSIONING-04 | MUST | 破坏义务/阈值变化升主版本，兼容扩展次版本，澄清修订补丁 | 变更说明匹配影响 |
| SPEC-DOCUMENTATION-VERSIONING-05 | MUST | 记录修改理由、条款ID、影响任务和验证，不只写“更新” | 版本差异可审阅 |
| SPEC-DOCUMENTATION-VERSIONING-06 | MUST | 任务包固定规范版本与状态，过期引用需重新评估 | 验证器拒绝stale standard |
| SPEC-DOCUMENTATION-VERSIONING-07 | MUST | 废弃说明替代版本、迁移期限和旧任务处理，不直接删正文 | 历史链接仍可解释 |
| SPEC-DOCUMENTATION-VERSIONING-08 | MUST | 仓库/Notion同时标版本与同步状态，失败不得声称一致 | 远端返回与本地摘要比对 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 评估条款兼容与正式状态
3. 更新正文/目录/引用和变更说明，提交相应审批
4. 校验所有引用与双端版本，记录未同步项
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

未批准保持REVIEW，不能因用户要求细化就自行授予正式规范批准。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

1.0.0 REVIEW content_status=COMPLETE表示细则完整待审；approval为空且不覆盖现有正式门禁。

### 异常或反例

生成文件后自动approved_by=Bean，或只改README状态而catalog仍DRAFT。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有版本/状态/引用一致，审批可追踪，任务包无失效规范且历史可还原。

证据目录：.artifacts/agent-system/<task>/documentation-versioning/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/documentation-sync.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/documentation/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





