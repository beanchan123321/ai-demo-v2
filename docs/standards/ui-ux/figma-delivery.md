---
id: SPEC-FIGMA-DELIVERY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ui_ux_designer
---

# Figma 交付规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

官方Figma设计读取、编辑、标注和开发交接。触发：设计创建、更新、实现或一致性验收。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：官方文件/节点、任务范围、设计系统。

输出：可编辑节点链接、版本说明、状态/令牌/资产映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

Figma认证/权限/额度不可用标BLOCKED；只能交付待审本地说明，不伪称已同步Figma。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

交付记录含官方fileKey、nodeId、sessionId和组件状态链接，开发从get_design_context适配现有工程。

### 异常或反例

只发一张截图，没有节点、状态、变量和交互，或生成另一个ai-demo-v2文件当新设计源。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：官方节点可访问可编辑，状态/令牌/交互/资产齐全，截图与实际节点一致；工具不可用项逐项披露。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/ui-ux/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





