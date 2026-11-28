---
id: SPEC-API-REQUESTS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# API 请求规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

前端HTTP客户端、错误、缓存和异步竞态。触发：API对接或请求缺陷。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：API契约、认证方式和现有客户端。

输出：请求封装、错误/重试/取消及状态验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-API-REQUESTS-01 | MUST | 统一复用客户端和baseURL配置，不在组件散写环境域名 | 环境切换与路径拼接检查 |
| SPEC-API-REQUESTS-02 | MUST | 认证凭证按现有安全机制管理，不写日志/URL或不安全持久化 | 请求、存储和日志样本检查 |
| SPEC-API-REQUESTS-03 | MUST | 精确处理HTTP与业务成功语义，401/403/404/5xx分别反馈 | 错误响应不能进入成功分支 |
| SPEC-API-REQUESTS-04 | MUST | 外部响应运行时校验关键结构，支持约定JSON媒体类型 | 坏JSON/错误结构/媒体类型负例 |
| SPEC-API-REQUESTS-05 | MUST | 配置有限超时、取消与幂等重试，非幂等操作不盲目重放 | 超时/断网/重复提交测试 |
| SPEC-API-REQUESTS-06 | MUST | 过期请求按序号或AbortController丢弃，切租户清缓存 | 慢旧响应不覆盖新状态 |
| SPEC-API-REQUESTS-07 | MUST | 分页/查询参数编码并白名单，敏感数据不放GET查询串 | 特殊字符和敏感字段检查 |
| SPEC-API-REQUESTS-08 | MUST | 缓存键包括必要租户/权限维度，登出清理，服务端仍授权 | 跨账号缓存隔离测试 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对实际客户端、契约和认证边界
3. 实现类型/校验/错误/超时/竞态处理
4. 用真实或明确mock故障验证状态恢复与无重复副作用
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

接口未实现标依赖阻塞；mock结果仅证明前端状态，不冒充API集成通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

请求404即进入资源不存在状态；并发搜索保留最后一次查询结果，旧响应被取消或丢弃。

### 异常或反例

catch后返回空数组显示“暂无数据”，掩盖403权限错误。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：成功、401/403/404/5xx、超时、坏JSON、取消、竞态和租户切换都有预期与证据。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





