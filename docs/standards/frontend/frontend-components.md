---
id: SPEC-FRONTEND-COMPONENTS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# 组件规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Vue组件API、复用、可访问性与测试。触发：组件新增、复用或公共API变化。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：组件库设计、已有使用处、Figma状态。

输出：组件实现/API说明/状态测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

缺组件测试框架则记录验证缺口，不虚构Vitest已通过；不为本任务擅自引入工具。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

搜索输入通过update:modelValue发事件，支持清空与键盘，结果加载由父页面管理。

### 异常或反例

组件通过document.querySelector改其他页面DOM，或禁用按钮仍触发提交。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js、lint-css。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：API、状态、事件、键盘、令牌和使用处兼容性均有记录，测试关注外部行为。

证据目录：.artifacts/agent-system/<task>/frontend-components/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





