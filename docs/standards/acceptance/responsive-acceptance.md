---
id: SPEC-RESPONSIVE-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# 响应式验收规范

规划对象：Acceptance；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

跨视口、缩放、方向与浏览器适配独立验收。触发：多端页面交付或布局修复。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：断点矩阵、实际页面、目标浏览器和设备。

输出：视口×状态结果、截图和兼容缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RESPONSIVE-ACCEPTANCE-01 | MUST | 使用响应式规范矩阵并检查实际断点±1px | 记录CSSpx、DPR、缩放和浏览器版本 |
| SPEC-RESPONSIVE-ACCEPTANCE-02 | MUST | body无非预期横滚，表格滚动限容器且关键操作可达 | scrollWidth/clientWidth及截图 |
| SPEC-RESPONSIVE-ACCEPTANCE-03 | MUST | 核心内容/动作不能因窄屏隐藏或被固定层遮挡 | 同任务跨视口完成 |
| SPEC-RESPONSIVE-ACCEPTANCE-04 | MUST | 文字200%和页面缩放400%按适用验证重排与可读 | 缩放证据与例外理由 |
| SPEC-RESPONSIVE-ACCEPTANCE-05 | MUST | 软键盘、横竖屏、安全区和弹层在约定移动设备验证 | 输入聚焦后任务可完成 |
| SPEC-RESPONSIVE-ACCEPTANCE-06 | MUST | 键盘/触控/无hover场景可操作，目标间距满足规范 | 输入方式逐项检查 |
| SPEC-RESPONSIVE-ACCEPTANCE-07 | MUST | 浏览器兼容仅对实际运行版本判定，模拟设备不等于真机 | 矩阵明确真实/模拟/未测 |
| SPEC-RESPONSIVE-ACCEPTANCE-08 | MUST | 空/长/错误/加载内容都跑矩阵，不只截图首屏 | 内容×状态覆盖 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认断点和浏览器/设备矩阵
3. 运行核心任务及缩放/方向/长内容检查
4. 保存每项结果和原始截图，定位缺陷并独立复验
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无页面/浏览器标BLOCKED，不用空CSS检查或桌面健康API替代。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

375px和断点±1px下完成表单提交，body不横滚；Safari未运行明确未覆盖。

### 异常或反例

只测1440px Chromium就宣称所有移动端和浏览器兼容。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、playwright、newman、figma。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：已约定矩阵每项有结果，溢出/遮挡/操作/缩放缺陷闭环，未测设备明确。

证据目录：.artifacts/agent-system/<task>/responsive-acceptance/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





