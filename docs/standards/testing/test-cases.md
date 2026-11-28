---
id: SPEC-TEST-CASES
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ai_test_engineer
---

# 测试用例规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

可重复的用例、数据、断言和证据。触发：生成、维护或评审用例。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：AC、状态/权限/边界和历史缺陷。

输出：用例表、数据集、执行与缺陷映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TEST-CASES-01 | MUST | 用例唯一ID关联AC/风险，包含前提、输入、步骤、预期和清理 | 独立接手者可执行 |
| SPEC-TEST-CASES-02 | MUST | 正例与负例分开，采用边界值/等价类而非堆重复样本 | 用例差异有覆盖意义 |
| SPEC-TEST-CASES-03 | MUST | 断言检查状态码、结构、关键值及副作用，不仅检查不抛错 | 错误数据必失败 |
| SPEC-TEST-CASES-04 | MUST | 测试数据无生产敏感内容，租户/身份/时间可控 | 数据来源与隔离说明 |
| SPEC-TEST-CASES-05 | MUST | 用例互相独立不依赖执行顺序，资源命名唯一 | 并行/重跑结果一致 |
| SPEC-TEST-CASES-06 | MUST | 涉及时间和随机明确固定时钟/seed或容差，禁止脆弱sleep | 重复执行无偶发失败 |
| SPEC-TEST-CASES-07 | MUST | 自动化失败保留期望/实际、日志/trace和输入，敏感值脱敏 | 证据可定位 |
| SPEC-TEST-CASES-08 | MUST | 测试本身须有反向验证，删除关键条件应能被用例发现 | 用坏响应或故障注入验证有效性 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 把AC转成正例、反例和边界数据
3. 明确每步可观察结果和副作用检查
4. 执行并用已知坏输入确认测试确实失败
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

测试失败先分应用缺陷/用例缺陷/环境，不能直接重试到通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

健康用例包含200/UP两种JSON媒体正例及401/404/503/DOWN/坏JSON/text负例，验证真实命令退出码。

### 异常或反例

test(() => expect(true).toBe(true))或只检查返回对象存在。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：全部用例有AC、输入和明确预期，关键反例证明确实可捕获缺陷。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





