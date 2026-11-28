---
id: SPEC-UI-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# UI 验收规范

规划对象：Acceptance；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

独立核对界面功能、语义、内容与状态。触发：页面/组件交付或UI修复后。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：AC、官方Figma、实际页面、实现摘要与报告。

输出：独立验收矩阵、截图、缺陷和结论。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UI-ACCEPTANCE-01 | MUST | 验收者不参与被验实现，独立读取实际页面和证据 | 实现/验收身份和版本记录 |
| SPEC-UI-ACCEPTANCE-02 | MUST | 明确环境、路由、角色、数据、浏览器、视口和设计节点 | 截图能复建条件 |
| SPEC-UI-ACCEPTANCE-03 | MUST | 检查核心任务真实结果，不能只检查HTTP/title | 操作后数据与状态符合AC |
| SPEC-UI-ACCEPTANCE-04 | MUST | 覆盖加载/空/错误/权限/禁用/成功和长内容 | 状态矩阵无未解释空项 |
| SPEC-UI-ACCEPTANCE-05 | MUST | 检查标签、可访问名称、键盘顺序、焦点及对比度 | 关键操作无鼠标可达 |
| SPEC-UI-ACCEPTANCE-06 | MUST | UI缺陷含步骤、期望/实际、截图位置和影响等级 | 实现者可复现 |
| SPEC-UI-ACCEPTANCE-07 | MUST | 无页面/节点/环境标BLOCKED，不把健康API当UI | 报告明确未验收范围 |
| SPEC-UI-ACCEPTANCE-08 | MUST | 必需失败或阻塞不可总PASS，修复后独立复验 | 结论逐AC聚合 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 锁定实际版本与验收矩阵，核对输入完整
3. 运行核心流程和状态/键盘检查
4. 形成分级发现并按同环境独立复测
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

证据摘要不一致需重验，不仅凭实现者截图或文字批准。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

有页面后独立操作编辑保存并核对列表真实更新；当前无Vue页面标UI BLOCKED。

### 异常或反例

健康端点200就给UI、视觉、响应式和浏览器兼容全部PASS。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、playwright、newman、figma。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：e2e-list、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：每个适用UI AC有独立实际证据，缺陷可复现且未覆盖清楚。

证据目录：.artifacts/agent-system/<task>/ui-acceptance/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





