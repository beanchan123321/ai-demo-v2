---
id: SPEC-VUE-DEVELOPMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# Vue 开发规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Vue3页面、路由、组合式状态与Pinia。触发：前端功能实现或缺陷修复。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、Figma、API和现有前端工程。

输出：页面/路由/store变更、状态与验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-VUE-DEVELOPMENT-01 | MUST | 先定位实际Vue应用入口（web/apps/* 微前端工作区），新应用搭建单独批准范围 | 不得编造build/typecheck/test脚本 |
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

缺Vue工程时报告能力前提；不得为规范任务擅自创建全新应用/技术栈。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

页面使用computed派生筛选结果，请求带取消和序号检查；失败保留可重试状态，切租户重置缓存。

### 异常或反例

watch中不断复制同一数组状态、异步旧响应覆盖新租户列表。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：现有工程构建及相关状态/竞态/权限路径可验证；若无应用仅判规范交付完成。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





