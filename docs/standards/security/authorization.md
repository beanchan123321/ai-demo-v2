---
id: SPEC-AUTHORIZATION
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: security_engineer
---

# 权限规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

认证、动作授权、对象和租户隔离。触发：新接口、角色、数据资源或权限调整。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：角色资源矩阵、认证机制和业务流程。

输出：授权规则、拒绝策略、审计与负例。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-AUTHORIZATION-01 | MUST | 默认拒绝，最小权限，服务端每个敏感动作执行授权 | 未显式授予动作均拒绝 |
| SPEC-AUTHORIZATION-02 | MUST | 身份从可信认证上下文获得，不信任请求userId/tenantId | 伪造身份/租户参数负例 |
| SPEC-AUTHORIZATION-03 | MUST | 动作权限与对象归属同时校验，批量请求逐项或整体按契约拒绝 | IDOR与批量混租户测试 |
| SPEC-AUTHORIZATION-04 | MUST | 角色变更、退出、过期和撤销后的凭证行为明确 | 旧Token/旧会话负例 |
| SPEC-AUTHORIZATION-05 | MUST | 管理员权限有范围约束与审计，不能默认跨所有租户 | 租户管理员与平台管理员区别 |
| SPEC-AUTHORIZATION-06 | MUST | 异步任务、消息、缓存和搜索继承必要授权上下文 | 上下文丢失/错租户拒绝 |
| SPEC-AUTHORIZATION-07 | MUST | 前端菜单/按钮只反映权限，不替代服务端防线 | 直接HTTP绕过UI仍拒绝 |
| SPEC-AUTHORIZATION-08 | MUST | 拒绝响应不泄对象存在或敏感字段，日志不含凭证 | 403/404策略按契约验证 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 建立角色×资源×动作×范围矩阵
3. 追踪认证到数据查询/异步的可信上下文
4. 用未登录/无权/错对象/错租户/过期身份验证
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

当前业务授权未实现不能报告安全通过；缺矩阵先提出待决项，不赋默认超级权限。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

成员即便拥有“查看文档”动作，也只能读取当前租户中被授权文档；知道另一租户ID仍被拒绝。

### 异常或反例

接口只校验JWT有效便按请求docId返回任意文档。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有敏感动作的认证、动作、对象、租户与撤销负例有结果且拒绝无副作用。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/security/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





