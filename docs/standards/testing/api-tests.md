---
id: SPEC-API-TESTS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# API 测试规范

规划对象：AI Test；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

真实HTTP契约、授权、数据隔离与错误测试。触发：接口开发、修复或部署验证。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：契约、授权本地环境、测试身份与数据。

输出：Newman或实际HTTP报告、断言及缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

环境/网络失败为BLOCKED或FAIL按原因，不跳过请求让报告变绿。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

Newman使用{{baseUrl}}{{healthPath}}，本地随机端口请求/actuator/health，断言200、UP及约定响应时间。

### 异常或反例

URL拼接//actuator/health返回404仍通过，或baseURL日志与实际Newman环境不一致。

## 8. 验证、工具和交付验收

适用工具：repository、maven、playwright、newman、jmeter、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：api-smoke、health-regression。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：真实目标正确、发现数非零、成功/错误/权限和边界用例有效，未覆盖接口明确。

证据目录：.artifacts/agent-system/<task>/api-tests/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/test-generation.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





