---
id: SPEC-RESPONSIVE-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# 响应式规范

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

布局在不同宽度、缩放、输入方式和内容长度下的适配。触发：新页面、多端设计或布局缺陷。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：页面结构、内容优先级、实际断点和目标设备。

输出：断点决策、布局/组件变换矩阵和视口验收表。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RESPONSIVE-DESIGN-01 | MUST | 断点由内容溢出和现有实现确定；缺省检查320/375/768/1024/1440 CSSpx并明确为待审测试矩阵 | 设计与实现记录实际断点 |
| SPEC-RESPONSIVE-DESIGN-02 | MUST | 窄屏保留核心任务，导航/表格/表单有明确重排和优先级 | 核心内容不可因隐藏而丢失 |
| SPEC-RESPONSIVE-DESIGN-03 | MUST | 页面避免横向溢出；必要数据表滚动局限容器且有操作提示 | body与容器滚动宽度检查 |
| SPEC-RESPONSIVE-DESIGN-04 | MUST | 触控目标待审最小24×24 CSSpx或符合间距例外，主操作推荐44×44 | 目标尺寸和间距实测 |
| SPEC-RESPONSIVE-DESIGN-05 | MUST | 200%文字缩放与400%页面缩放按适用检查重排，固定元素不遮内容 | 缩放后核心操作可达 |
| SPEC-RESPONSIVE-DESIGN-06 | MUST | 不只依赖hover，触控/键盘均可显示说明和操作 | 触控模拟与Tab路径 |
| SPEC-RESPONSIVE-DESIGN-07 | MUST | 弹层高度、虚拟键盘、安全区和横竖屏有处理 | 小屏表单底部按钮可见 |
| SPEC-RESPONSIVE-DESIGN-08 | MUST | 断点前后1px、极长文本、空/加载/错误均检查 | 状态×宽度矩阵有截图 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 找真实布局断点和易溢出内容
3. 设计导航、表格和弹窗的重排规则
4. 在矩阵和边界宽度走查并记录差异、设备和缩放
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

没有页面或浏览器环境标BLOCKED/N/A依据，不以空Stylelint证明响应式通过。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

列表窄屏使用卡片优先显示标题与状态，次要字段可展开；数据表保留受控横向滚动而body不横滚。

### 异常或反例

用display:none隐藏全部表格操作或写死1440px页面宽度。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：测试矩阵覆盖窄/中/宽、断点边界、缩放和触控，核心路径无遮挡/丢失/非预期溢出。

证据目录：.artifacts/agent-system/<task>/responsive-design/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/responsive/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





