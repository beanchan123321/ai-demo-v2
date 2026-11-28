---
id: SPEC-DOCUMENTATION-SYNC
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: tech_writer
---

# 文档同步规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

代码、规范、Agent配置和Notion的同批次一致性。触发：能力、命令、权限、规范或技术栈变化。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：实际diff、事实源、官方Notion节点和同步清单。

输出：更新文件、远端结果、同步状态与待办。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-SYNC-01 | MUST | 变更先识别代码/配置/手册/索引/规范/Notion受影响点 | 同步清单无关键漏项 |
| SPEC-DOCUMENTATION-SYNC-02 | MUST | 以真实源码和命令结果更新，不把历史日志当现状 | 每项事实核验日期明确 |
| SPEC-DOCUMENTATION-SYNC-03 | MUST | Notion写前读取原文与语法规范，做最小目标修改 | 保留子页/数据库/无关内容 |
| SPEC-DOCUMENTATION-SYNC-04 | MUST | 外部写入保留返回ID/URL和成功状态；失败记录待同步 | 不以发起调用代表完成 |
| SPEC-DOCUMENTATION-SYNC-05 | MUST | 12Agent/59规范/12Workflow等计数和映射从catalog生成 | 各入口数字一致 |
| SPEC-DOCUMENTATION-SYNC-06 | MUST | 本地未Git提交/推送不得把GitHub blob链接称已更新 | 报告仓库与远端状态 |
| SPEC-DOCUMENTATION-SYNC-07 | MUST | 新命令、路径、权限要同步registry/runbook/任务包/验证器 | 自动关联校验通过 |
| SPEC-DOCUMENTATION-SYNC-08 | MUST | 同步不擅自变更正式规范或架构；冲突提出明确差异 | 既有批准规则保留 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从diff生成受影响清单并读取当前远端
3. 更新本地规范和导航，最小同步已授权Notion页面
4. 核对工具返回、文件摘要和待同步项，提交报告
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

网络/权限限制保留本地成果与可审阅同步内容，明确未完成外部步骤。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

新增Acceptance配置后同批更新registry、runbook、规范catalog、AGENTS和Notion 07分区，并记录返回URL；Git按明确用户授权和机器策略执行；本批已授权主控本地add/commit。

### 异常或反例

只改12角色表而实际只存在10个TOML，或未调用Notion却说已同步。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有受影响入口一致，远端成功有工具证据，失败项有明确本地内容和后续动作。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/documentation/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





