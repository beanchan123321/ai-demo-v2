---
id: SPEC-FRONTEND-COMPONENTS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# 组件规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Vue组件API、复用、可访问性与测试。触发：组件新增、复用或公共API变化。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：组件库设计、已有使用处、Figma状态。

输出：组件实现/API说明/状态测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-FRONTEND-COMPONENTS-01 | MUST | 优先复用既有组件和Element Plus，业务封装只补需求差异 | 使用处与复用评估 |
| SPEC-FRONTEND-COMPONENTS-02 | MUST | props/emit/slot定义类型、默认、校验及受控约定 | 父子状态一致性测试 |
| SPEC-FRONTEND-COMPONENTS-03 | MUST | 组件不直接耦合无关store和路由，业务副作用由明确拥有者处理 | 数据流和副作用边界审查 |
| SPEC-FRONTEND-COMPONENTS-04 | MUST | 提供可访问名称、label关联、键盘操作与焦点恢复 | 语义和键盘检查 |
| SPEC-FRONTEND-COMPONENTS-05 | MUST | 样式使用令牌和局部作用域，深层覆盖限制范围和理由 | 无全局污染/未登记硬编码 |
| SPEC-FRONTEND-COMPONENTS-06 | MUST | 暴露必要状态而不泄漏内部DOM，禁止通过实例强改私有结构 | API稳定和升级测试 |
| SPEC-FRONTEND-COMPONENTS-07 | MUST | 组件样例覆盖空/长/禁用/加载/错误及窄屏 | 状态实例与截图 |
| SPEC-FRONTEND-COMPONENTS-08 | MUST | 测试验证用户事件和结果，避免仅快照/内部方法镜像 | 能捕获实际行为回归 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 对照设计和使用处定义最小公共API
3. 实现语义、状态与事件，组装真实场景
4. 检查关键交互与兼容影响，有框架才运行组件测试
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

缺组件测试框架则记录验证缺口，不虚构Vitest已通过；不为本任务擅自引入工具。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

搜索输入通过update:modelValue发事件，支持清空与键盘，结果加载由父页面管理。

### 异常或反例

组件通过document.querySelector改其他页面DOM，或禁用按钮仍触发提交。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：API、状态、事件、键盘、令牌和使用处兼容性均有记录，测试关注外部行为。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





