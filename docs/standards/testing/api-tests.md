---
id: SPEC-API-TESTS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ai_test_engineer
---

# API 测试规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

真实HTTP契约、授权、数据隔离与错误测试。触发：接口开发、修复或部署验证。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：契约、授权本地环境、测试身份与数据。

输出：Newman或实际HTTP报告、断言及缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-API-TESTS-01 | MUST | 先验证实际目标地址和环境，不默认调用生产/外网 | 报告最终baseURL和路径 |
| SPEC-API-TESTS-02 | MUST | 路径规范化防双斜杠/绝对URL覆盖，禁携带凭证到错误域 | 构造URL与最终请求核对 |
| SPEC-API-TESTS-03 | MUST | 精确断言约定HTTP码、媒体类型、JSON结构和关键业务值 | 401/404不能算成功 |
| SPEC-API-TESTS-04 | MUST | 认证/动作/对象/租户负例同时检查无数据泄漏和副作用 | 拒绝前后数据/响应核对 |
| SPEC-API-TESTS-05 | MUST | 边界、坏JSON、重复请求、超时与并发按接口风险覆盖 | 每风险映射用例 |
| SPEC-API-TESTS-06 | MUST | 请求重定向受控，健康边界检查不得自动跟随远端重定向 | 3xx负例失败且不访问外部 |
| SPEC-API-TESTS-07 | MUST | 性能断言标明条件，单次<2000ms不代表容量SLA | 报告单请求耗时与局限 |
| SPEC-API-TESTS-08 | MUST | 报告请求/断言数量和失败详情，Token/敏感数据不落原始日志 | 脱敏证据可复验 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对目标、契约、身份和数据隔离
3. 执行正反例并查看真实请求URL与响应
4. 保存断言数、失败和副作用，回到AC判断
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

环境/网络失败为BLOCKED或FAIL按原因，不跳过请求让报告变绿。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

Newman使用{{baseUrl}}{{healthPath}}，本地随机端口请求/actuator/health，断言200、UP及约定响应时间。

### 异常或反例

URL拼接//actuator/health返回404仍通过，或baseURL日志与实际Newman环境不一致。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：真实目标正确、发现数非零、成功/错误/权限和边界用例有效，未覆盖接口明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





