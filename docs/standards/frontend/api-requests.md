---
id: SPEC-API-REQUESTS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# API 请求规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

前端HTTP客户端、错误、缓存和异步竞态。触发：API对接或请求缺陷。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：API契约、认证方式和现有客户端。

输出：请求封装、错误/重试/取消及状态验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

接口未实现标依赖阻塞；mock结果仅证明前端状态，不冒充API集成通过。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

请求404即进入资源不存在状态；并发搜索保留最后一次查询结果，旧响应被取消或丢弃。

### 异常或反例

catch后返回空数组显示“暂无数据”，掩盖403权限错误。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：成功、401/403/404/5xx、超时、坏JSON、取消、竞态和租户切换都有预期与证据。

证据目录：.artifacts/agent-system/<task>/api-requests/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





