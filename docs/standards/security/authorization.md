---
id: SPEC-AUTHORIZATION
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 权限规范

规划对象：Security；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

认证、动作授权、对象和租户隔离。触发：新接口、角色、数据资源或权限调整。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：角色资源矩阵、认证机制和业务流程。

输出：授权规则、拒绝策略、审计与负例。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

当前业务授权未实现不能报告安全通过；缺矩阵先提出待决项，不赋默认超级权限。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

成员即便拥有“查看文档”动作，也只能读取当前租户中被授权文档；知道另一租户ID仍被拒绝。

### 异常或反例

接口只校验JWT有效便按请求docId返回任意文档。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有敏感动作的认证、动作、对象、租户与撤销负例有结果且拒绝无副作用。

证据目录：.artifacts/agent-system/<task>/authorization/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/security-audit.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/security/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





