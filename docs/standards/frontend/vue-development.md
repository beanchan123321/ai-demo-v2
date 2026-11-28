---
id: SPEC-VUE-DEVELOPMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# Vue 开发规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Vue3页面、路由、组合式状态与Pinia。触发：前端功能实现或缺陷修复。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、Figma、API和现有前端工程。

输出：页面/路由/store变更、状态与验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-VUE-DEVELOPMENT-01 | MUST | 先定位实际Vue应用入口；当前仅质量package，缺应用时单独批准搭建范围 | 不得编造build/typecheck/test脚本 |
| SPEC-VUE-DEVELOPMENT-02 | MUST | 优先Vue3组合式与现有写法，组件保持单职责，复用Element Plus | 组件依赖与复用理由 |
| SPEC-VUE-DEVELOPMENT-03 | MUST | props单向流动，事件通知上层，派生状态使用computed不重复保存 | 没有直接改props或重复源 |
| SPEC-VUE-DEVELOPMENT-04 | MUST | Pinia只保存跨页业务状态，局部表单/弹层留组件；退出清理租户状态 | 切账号/租户无旧数据闪现 |
| SPEC-VUE-DEVELOPMENT-05 | MUST | 路由元信息和守卫改善体验，服务端仍逐请求授权 | 前端隐藏不当作权限保障 |
| SPEC-VUE-DEVELOPMENT-06 | MUST | 监听和异步请求在卸载/切换时清理，过期响应不得覆盖新状态 | 快速导航和竞态测试 |
| SPEC-VUE-DEVELOPMENT-07 | MUST | 页面覆盖加载/空/错误/权限/成功及重试，不吞异常 | 状态矩阵和真实接口失败截图 |
| SPEC-VUE-DEVELOPMENT-08 | MUST | 根据Figma节点和令牌实现，结构变化同步设计说明 | 节点→组件→AC可追踪 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认应用与工具存在，读取相关页面和设计
3. 实现最小页面/store/路由及全部状态
4. 执行实际可用lint/构建/页面检查，未有脚本明确缺口
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

缺Vue工程时报告能力前提；不得为规范任务擅自创建全新应用/技术栈。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

页面使用computed派生筛选结果，请求带取消和序号检查；失败保留可重试状态，切租户重置缓存。

### 异常或反例

watch中不断复制同一数组状态、异步旧响应覆盖新租户列表。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js、lint-css。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：现有工程构建及相关状态/竞态/权限路径可验证；若无应用仅判规范交付完成。

证据目录：.artifacts/agent-system/<task>/vue-development/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





