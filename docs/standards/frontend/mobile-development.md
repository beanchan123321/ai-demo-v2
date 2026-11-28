---
id: SPEC-MOBILE-DEVELOPMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# 移动端开发规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

移动浏览器页面、触控、键盘和弱网实现。触发：移动交付或响应式功能。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：响应式设计、目标设备和核心任务。

输出：移动布局、交互与设备矩阵验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

无移动应用/设备标未覆盖；禁止用桌面截图直接宣称移动端通过。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

375px宽下表单单列，键盘打开可滚动到提交，失败保留输入并显示重试。

### 异常或反例

底部按钮被软键盘挡住，禁止用户缩放后声称无溢出。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js、lint-css。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：核心任务在约定移动矩阵和失败条件可完成，未验证真机/浏览器范围明确。

证据目录：.artifacts/agent-system/<task>/mobile-development/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





