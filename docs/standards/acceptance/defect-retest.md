---
id: SPEC-DEFECT-RETEST
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: acceptance
---

# 缺陷复测规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

独立验证缺陷修复和关闭依据。触发：缺陷标记待复测或修复交付。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：原缺陷步骤/证据、修复diff、版本和关联AC。

输出：原例与变体复测、回归影响和状态。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DEFECT-RETEST-01 | MUST | 锁定缺陷ID、原环境、输入、期望/实际与原始失败 | 无法复现条件需明确 |
| SPEC-DEFECT-RETEST-02 | MUST | 读取实际修复文件和版本，不只听取完成说明 | diff与测试证据摘要一致 |
| SPEC-DEFECT-RETEST-03 | MUST | 复测原步骤必须得到正确结果，不能换输入/目标绕开 | 前后条件相同或差异说明 |
| SPEC-DEFECT-RETEST-04 | MUST | 验证相邻边界、负例和受影响调用者，避免局部补丁漏变体 | 回归范围有依据 |
| SPEC-DEFECT-RETEST-05 | MUST | 实现者与验收者分离，AI Test执行和Acceptance独立判定可串行 | 身份与写域可查 |
| SPEC-DEFECT-RETEST-06 | MUST | 失败/阻塞保持开放，不用未复现自动判修复 | 状态与证据一致 |
| SPEC-DEFECT-RETEST-07 | MUST | 保留首次失败、修复后结果和剩余风险，安全证据脱敏 | 链路可追踪 |
| SPEC-DEFECT-RETEST-08 | MUST | Jira / Notion工单关闭遵循实际权限和证据；本地报告通过不自动做Git/生产操作 | 无越权发布/提交 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 重建原缺陷条件并核对修复摘要
3. 执行原例、变体和必要回归
4. 形成独立结论，未解决留明确拥有者与下一步
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

复测环境不同无法证明时NEEDS_REVIEW/BLOCKED；不把重试偶尔通过当关闭依据。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

404误判缺陷用原404+UP响应复测，实际Playwright必须失败；200/UP仍通过且坏JSON不能过。

### 异常或反例

只看到代码改为===200就关闭，或用新接口避免原路径失败。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：原缺陷及关键变体独立复验有效，版本/证据/未覆盖完整，关闭依据能由他人复查。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





