---
id: SPEC-SECURITY-TESTING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: security_engineer
---

# 安全测试规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

授权范围内的静态、动态和AI安全测试。触发：安全审计、敏感功能或漏洞复测。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：明确目标/授权、威胁模型、测试身份和限额。

输出：可复现发现、原始脱敏证据和复测。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SECURITY-TESTING-01 | MUST | 先定环境/目标/账户/时间/负载和禁止动作，默认不测生产 | 实际请求与授权范围一致 |
| SPEC-SECURITY-TESTING-02 | MUST | 覆盖认证/授权/租户/注入/XSS/SSRF/上传按风险选用 | 威胁→用例→结果映射 |
| SPEC-SECURITY-TESTING-03 | MUST | AI测试包含提示注入、工具越权、跨租户检索和敏感外传 | 恶意语料与预期拒绝可复验 |
| SPEC-SECURITY-TESTING-04 | MUST | 静态/依赖/容器扫描分别报告真实工具和覆盖 | 工具缺失不伪造报告 |
| SPEC-SECURITY-TESTING-05 | MUST | 发现包含位置、前提、步骤、期望实际、影响和最小复现 | 不发布可用密钥或业务数据 |
| SPEC-SECURITY-TESTING-06 | MUST | 按P0-P3定级并说明可利用条件，高风险阻断交付 | 等级与影响证据一致 |
| SPEC-SECURITY-TESTING-07 | MUST | 复测原载荷和变体并检查修复副作用，不能只相信修复说明 | 修复前后响应和代码摘要 |
| SPEC-SECURITY-TESTING-08 | MUST | 证据脱敏、访问受限并定义保留，拒绝破坏性扫描/生产数据写 | 无授权副作用 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认目标与威胁优先级，probe工具
3. 执行最小可复现安全用例并保留原始脱敏结果
4. 分诊修复，独立复测原载荷及邻近风险
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

工具/权限不足标BLOCKED并提供确认过的替代覆盖；禁止把未发现字面量密钥当完整安全通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

在本地合成租户A/B测试文档检索隔离；对恶意提示请求越权工具要求拒绝且无外部调用。

### 异常或反例

对未授权生产地址跑高并发攻击，或只检查JWT签名便宣称权限安全。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：授权明确、重点威胁有真实结果、高风险闭环，未覆盖和扫描工具局限清楚。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/security/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





