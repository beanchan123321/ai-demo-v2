---
id: SPEC-RESPONSIVE-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ui_ux_designer
---

# 响应式规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

布局在不同宽度、缩放、输入方式和内容长度下的适配。触发：新页面、多端设计或布局缺陷。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：页面结构、内容优先级、实际断点和目标设备。

输出：断点决策、布局/组件变换矩阵和视口验收表。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

没有页面或浏览器环境标BLOCKED/N/A依据，不以空Stylelint证明响应式通过。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

列表窄屏使用卡片优先显示标题与状态，次要字段可展开；数据表保留受控横向滚动而body不横滚。

### 异常或反例

用display:none隐藏全部表格操作或写死1440px页面宽度。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：测试矩阵覆盖窄/中/宽、断点边界、缩放和触控，核心路径无遮挡/丢失/非预期溢出。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/responsive/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





