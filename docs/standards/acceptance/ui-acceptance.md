---
id: SPEC-UI-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: acceptance
---

# UI 验收规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

独立核对界面功能、语义、内容与状态。触发：页面/组件交付或UI修复后。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：AC、官方Figma、实际页面、实现摘要与报告。

输出：独立验收矩阵、截图、缺陷和结论。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

证据摘要不一致需重验，不仅凭实现者截图或文字批准。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

有页面后独立操作编辑保存并核对列表真实更新；当前无Vue页面标UI BLOCKED。

### 异常或反例

健康端点200就给UI、视觉、响应式和浏览器兼容全部PASS。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：每个适用UI AC有独立实际证据，缺陷可复现且未覆盖清楚。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





