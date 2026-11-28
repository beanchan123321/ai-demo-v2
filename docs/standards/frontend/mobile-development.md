---
id: SPEC-MOBILE-DEVELOPMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# 移动端开发规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

移动浏览器页面、触控、键盘和弱网实现。触发：移动交付或响应式功能。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：响应式设计、目标设备和核心任务。

输出：移动布局、交互与设备矩阵验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-MOBILE-DEVELOPMENT-01 | MUST | viewport与CSSpx正确，禁止禁用缩放以掩盖布局 | 真机/模拟器缩放检查 |
| SPEC-MOBILE-DEVELOPMENT-02 | MUST | 小屏保持核心动作可达，固定底栏处理safe-area和键盘遮挡 | 输入聚焦后底部操作仍可用 |
| SPEC-MOBILE-DEVELOPMENT-03 | MUST | 触控目标和间距满足响应式规范，hover有触控替代 | 误触与菜单展开检查 |
| SPEC-MOBILE-DEVELOPMENT-04 | MUST | 表单input类型/inputmode/autocomplete符合数据，错误不丢输入 | 软键盘与中文输入走查 |
| SPEC-MOBILE-DEVELOPMENT-05 | MUST | 弱网显示状态并可重试，避免无限loading和重复副作用 | 超时/断网恢复测试 |
| SPEC-MOBILE-DEVELOPMENT-06 | MUST | 图片和列表按需求控制体积/懒加载，不隐藏关键信息 | 网络记录与长列表交互 |
| SPEC-MOBILE-DEVELOPMENT-07 | MUST | 横竖屏、返回键、深链接与刷新保持业务状态或明确恢复 | 导航与草稿场景检查 |
| SPEC-MOBILE-DEVELOPMENT-08 | MUST | 浏览器矩阵记录真实版本，模拟设备不等于真机兼容通过 | 报告设备/系统/浏览器/视口 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认设备、浏览器和核心操作矩阵
3. 实现布局、触控、表单与弱网恢复
4. 按矩阵验证方向/键盘/缩放/网络和长内容
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无移动应用/设备标未覆盖；禁止用桌面截图直接宣称移动端通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

375px宽下表单单列，键盘打开可滚动到提交，失败保留输入并显示重试。

### 异常或反例

底部按钮被软键盘挡住，禁止用户缩放后声称无溢出。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：核心任务在约定移动矩阵和失败条件可完成，未验证真机/浏览器范围明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





