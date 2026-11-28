---
id: STD-PRODUCT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: product_manager
---

# 产品与需求领域总则

## 1. 目的和适用范围

业务规则、范围、状态、验收与变更管理。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-PRODUCT-REQUIREMENTS-01 | 每项REQ写明业务问题、目标用户、触发条件和可观察结果，区分事实/假设/待确认 | 抽查每项REQ可追溯用户原话或业务证据 |
| SPEC-PRODUCT-REQUIREMENTS-02 | 定义纳入和不纳入范围、上下游影响，未明确的业务规则列为待决项 | 范围表与受影响接口/页面对应 |
| SPEC-BUSINESS-PROCESS-01 | 流程标识唯一，包含开始条件、结束条件、参与者、输入和结果 | 从入口能够走到成功和失败出口 |
| SPEC-BUSINESS-PROCESS-02 | 每个状态说明允许动作、操作者、前置条件、持久化数据和下一状态 | 状态迁移表无含糊箭头 |
| SPEC-USER-STORIES-01 | 故事采用角色、场景、动作、价值四要素，价值必须可观察 | 故事不是“建表/写组件”等纯实现列表 |
| SPEC-USER-STORIES-02 | 以完整用户结果做纵向切片，技术子任务归属故事 | 每个切片具备入口和完成结果 |
| SPEC-ACCEPTANCE-CRITERIA-01 | 每个AC使用稳定ID并表达Given/When/Then或等价三要素 | 含明确前提、动作和唯一可判定期望 |
| SPEC-ACCEPTANCE-CRITERIA-02 | 正常与异常分开编号，不使用“正常/合理/友好”等模糊期望 | 检查结果可判PASS或FAIL |

## 5. 推荐实施顺序与依赖

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [产品需求规范](product-requirements.md)：8条规则，product_manager，requirement-analysis
- [业务流程规范](business-process.md)：8条规则，product_manager，requirement-analysis
- [用户故事规范](user-stories.md)：8条规则，product_manager，requirement-analysis
- [验收标准规范](acceptance-criteria.md)：8条规则，product_manager，requirement-analysis

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：AC-HEALTH：给定目标健康检查，返回 200 且 JSON.status=UP 时成功；401/404/503/DOWN/坏 JSON 失败。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

任务包校验 + AC→测试映射，需求责任人复核。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


