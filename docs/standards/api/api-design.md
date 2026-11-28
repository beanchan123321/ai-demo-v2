---
id: SPEC-API-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: solution_architect
---

# API 设计规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

HTTP/异步接口契约和兼容演进。触发：新增或修改接口/事件。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ、权限、现有路由与数据字典。

输出：接口契约、错误表、示例和兼容分析。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-API-DESIGN-01 | MUST | 路径复用现有命名和版本约定，资源与动作语义清楚 | 路由不冲突且方法语义一致 |
| SPEC-API-DESIGN-02 | MUST | 请求/响应字段声明类型、长度、必填、空值、时区、枚举和样例 | 契约字段与实现一致 |
| SPEC-API-DESIGN-03 | MUST | 创建/更新/查询/受理使用明确HTTP成功码，4xx/5xx不能算成功 | 状态码和body双重断言 |
| SPEC-API-DESIGN-04 | MUST | 错误含稳定业务码、可理解消息和关联ID，不能泄漏堆栈/SQL/凭证 | 异常响应快照审查 |
| SPEC-API-DESIGN-05 | MUST | 每个接口说明认证、动作授权、对象归属和租户约束 | 未认证/越权/跨租户负例 |
| SPEC-API-DESIGN-06 | MUST | 分页固定排序和上限，筛选白名单，大结果采用受控分页或导出 | 边界/恶意排序与大页请求测试 |
| SPEC-API-DESIGN-07 | MUST | 写接口说明幂等、重试、并发控制；异步受理提供状态查询契约 | 重复提交和并发冲突结果可判定 |
| SPEC-API-DESIGN-08 | MUST | 字段删改、错误码和默认变更做兼容评估；文档依赖保留但默认关闭 | 不为文档开放/v3/api-docs/doc.html |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 检索当前路由与调用者，对齐需求及字段
3. 写正常与异常请求响应和授权矩阵
4. 用真实请求验证契约，回查调用方兼容与文档一致性
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

不把所有错误包为HTTP200；接口文档禁用时采用仓库契约，不擅自开启暴露。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

GET /actuator/health接受application/vnd.spring-boot.actuator.v3+json但仍精确要求200和status=UP；坏JSON失败。

### 异常或反例

只判断status<500、忽略Content-Type和body，或用客户端tenantId作为授权依据。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：字段、状态、错误、权限、边界、幂等与兼容条款都有正反例，实际接口测试有发现数。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/api/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





