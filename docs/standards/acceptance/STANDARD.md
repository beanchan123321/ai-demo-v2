---
id: STD-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: acceptance
---

# 独立验收领域总则

## 1. 目的和适用范围

功能、UI、交互、响应式与缺陷复测。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| UI 页面功能验收 | `docs/standards/acceptance/ui-acceptance.md` | 独立核验真实页面与任务结果 |
| 视觉还原比对 | `docs/standards/acceptance/visual-consistency.md` | 同节点版本比对布局与令牌 |
| 交互动作验收 | `docs/standards/acceptance/interaction-acceptance.md` | 触发到取消全链路与幂等 |
| 响应式验收 | `docs/standards/acceptance/responsive-acceptance.md` | 断点矩阵与横滚遮挡检查 |
| 缺陷复测 | `docs/standards/acceptance/defect-retest.md` | 原步骤复现与修复文件核对 |

验收口径：独立验收按 AC 逐项核对真实产物与证据，作者自验不替代独立验收；存量 JaCoCo 1% 为构建防回归下限，本次任务新增/修改核心业务逻辑的三态单测（正常/边界/异常）纳入验收核对项。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-UI-ACCEPTANCE-01 | 验收者不参与被验实现，独立读取实际页面和证据 | 实现/验收身份和版本记录 |
| SPEC-UI-ACCEPTANCE-02 | 明确环境、路由、角色、数据、浏览器、视口和设计节点 | 截图能复建条件 |
| SPEC-VISUAL-CONSISTENCY-01 | 先对齐视口、缩放、字体、数据、主题和状态再比较 | 差异条件记录完整 |
| SPEC-VISUAL-CONSISTENCY-02 | 使用同一官方Figma节点及版本，不用过期导出当依据 | 设计来源与截图可追踪 |
| SPEC-INTERACTION-ACCEPTANCE-01 | 按触发→等待→成功/失败/取消完整验证，不止点击后有响应 | 每转换有实际结果 |
| SPEC-INTERACTION-ACCEPTANCE-02 | 连点/重复提交不产生额外副作用，重试符合幂等约定 | 数据和请求次数核对 |
| SPEC-RESPONSIVE-ACCEPTANCE-01 | 使用响应式规范矩阵并检查实际断点±1px | 记录CSSpx、DPR、缩放和浏览器版本 |
| SPEC-RESPONSIVE-ACCEPTANCE-02 | body无非预期横滚，表格滚动限容器且关键操作可达 | scrollWidth/clientWidth及截图 |
| SPEC-DEFECT-RETEST-01 | 锁定缺陷ID、原环境、输入、期望/实际与原始失败 | 无法复现条件需明确 |
| SPEC-DEFECT-RETEST-02 | 读取实际修复文件和版本，不只听取完成说明 | diff与测试证据摘要一致 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [UI 验收规范](ui-acceptance.md)：8条规则，acceptance，responsive-check
- [视觉一致性规范](visual-consistency.md)：8条规则，acceptance，responsive-check
- [交互验收规范](interaction-acceptance.md)：8条规则，acceptance，responsive-check
- [响应式验收规范](responsive-acceptance.md)：8条规则，acceptance，responsive-check
- [缺陷复测规范](defect-retest.md)：8条规则，acceptance，responsive-check

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：未参与实现者读取实际文件与原始结果后判定。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

原始报告与独立复测。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


