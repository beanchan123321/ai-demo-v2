---
id: SPEC-FIGMA-DELIVERY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# Figma 交付规范

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

官方Figma设计读取、编辑、标注和开发交接。触发：设计创建、更新、实现或一致性验收。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：官方文件/节点、任务范围、设计系统。

输出：可编辑节点链接、版本说明、状态/令牌/资产映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-FIGMA-DELIVERY-01 | MUST | 使用官方文件并在已知fileKey后先create_session，同任务复用sessionId | 会话与节点链接写入交付记录 |
| SPEC-FIGMA-DELIVERY-02 | MUST | 先search_design_system查现有组件/变量，from-scratch再get_libraries | 工具结果证明复用或确实缺失 |
| SPEC-FIGMA-DELIVERY-03 | MUST | use_figma/get_design_context前读取对应技能，按真实schema调用 | 保留调用摘要和返回节点 |
| SPEC-FIGMA-DELIVERY-04 | MUST | 节点语义命名，布局采用合适Auto Layout与约束，避免全部绝对定位 | 改变容器宽度检查布局 |
| SPEC-FIGMA-DELIVERY-05 | MUST | 交付默认/焦点/加载/错误/空/权限/禁用及响应式状态 | 节点与状态矩阵逐项对应 |
| SPEC-FIGMA-DELIVERY-06 | MUST | 注明组件变体、变量模式、交互、间距和导出格式；图片授权来源可查 | 开发无需测截图猜关键值 |
| SPEC-FIGMA-DELIVERY-07 | MUST | 设计到代码保留节点→组件→令牌映射，Code Connect仅在实际配置后宣称存在 | 检查真实映射与资产文件 |
| SPEC-FIGMA-DELIVERY-08 | MUST | 改已有文件不重复建项目/设计文件；不得把工具失败写为交付成功 | 保存错误、重试与未覆盖项 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 创建会话并读技能/查设计系统，定位真实节点
3. 在授权范围编辑设计与状态，检查布局和变量
4. 获取截图/节点元数据核对，交付节点链接和变更影响
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

Figma认证/权限/额度不可用标BLOCKED；只能交付待审本地说明，不伪称已同步Figma。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

交付记录含官方fileKey、nodeId、sessionId和组件状态链接，开发从get_design_context适配现有工程。

### 异常或反例

只发一张截图，没有节点、状态、变量和交互，或生成另一个ai-demo-v2文件当新设计源。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：官方节点可访问可编辑，状态/令牌/交互/资产齐全，截图与实际节点一致；工具不可用项逐项披露。

证据目录：.artifacts/agent-system/<task>/figma-delivery/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/ui-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/ui-ux/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





