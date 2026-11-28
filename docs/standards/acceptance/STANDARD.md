---
id: STD-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# 独立验收领域总则

## 1. 目的和适用范围

功能、UI、交互、响应式与缺陷复测。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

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

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [UI 验收规范](ui-acceptance.md)：8条规则，acceptance，responsive-check
- [视觉一致性规范](visual-consistency.md)：8条规则，acceptance，responsive-check
- [交互验收规范](interaction-acceptance.md)：8条规则，acceptance，responsive-check
- [响应式验收规范](responsive-acceptance.md)：8条规则，acceptance，responsive-check
- [缺陷复测规范](defect-retest.md)：8条规则，acceptance，responsive-check

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：未参与实现者读取实际文件与原始结果后判定。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

原始报告与独立复测。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


