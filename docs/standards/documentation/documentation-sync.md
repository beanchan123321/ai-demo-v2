---
id: SPEC-DOCUMENTATION-SYNC
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: tech_writer
---

# 文档同步规范

规划对象：Documentation；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

代码、规范、Agent配置和ONES Wiki的同批次一致性。触发：能力、命令、权限、规范或技术栈变化。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：实际diff、事实源、官方ONES Wiki节点和同步清单。

输出：更新文件、远端结果、同步状态与待办。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-SYNC-01 | MUST | 变更先识别代码/配置/手册/索引/规范/ONES Wiki受影响点 | 同步清单无关键漏项 |
| SPEC-DOCUMENTATION-SYNC-02 | MUST | 以真实源码和命令结果更新，不把历史日志当现状 | 每项事实核验日期明确 |
| SPEC-DOCUMENTATION-SYNC-03 | MUST | ONES Wiki写前读取原文与语法规范，做最小目标修改 | 保留子页/数据库/无关内容 |
| SPEC-DOCUMENTATION-SYNC-04 | MUST | 外部写入保留返回ID/URL和成功状态；失败记录待同步 | 不以发起调用代表完成 |
| SPEC-DOCUMENTATION-SYNC-05 | MUST | 12Agent/59规范/12Workflow等计数和映射从catalog生成 | 各入口数字一致 |
| SPEC-DOCUMENTATION-SYNC-06 | MUST | 本地未Git提交/推送不得把GitHub blob链接称已更新 | 报告仓库与远端状态 |
| SPEC-DOCUMENTATION-SYNC-07 | MUST | 新命令、路径、权限要同步registry/runbook/任务包/验证器 | 自动关联校验通过 |
| SPEC-DOCUMENTATION-SYNC-08 | MUST | 同步不擅自变更正式规范或架构；冲突提出明确差异 | 既有批准规则保留 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从diff生成受影响清单并读取当前远端
3. 更新本地规范和导航，最小同步已授权ONES Wiki页面
4. 核对工具返回、文件摘要和待同步项，提交报告
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

网络/权限限制保留本地成果与可审阅同步内容，明确未完成外部步骤。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

新增Acceptance配置后同批更新registry、runbook、规范catalog、AGENTS和ONES Wiki 07分区，并记录返回URL；Git按明确用户授权和机器策略执行；本批已授权主控本地add/commit。

### 异常或反例

只改12角色表而实际只存在10个TOML，或未调用ONES Wiki却说已同步。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有受影响入口一致，远端成功有工具证据，失败项有明确本地内容和后续动作。

证据目录：.artifacts/agent-system/<task>/documentation-sync/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/documentation-sync.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/documentation/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





