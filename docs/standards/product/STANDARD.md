---
id: STD-PRODUCT
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: product_manager
---

# 产品与需求领域总则

## 1. 目的和适用范围

业务规则、范围、状态、验收与变更管理。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 需求编写 | `docs/standards/product/product-requirements.md` | REQ事实假设与范围边界 |
| 业务流程建模 | `docs/standards/product/business-process.md` | 流程标识状态与异步语义 |
| 用户故事 | `docs/standards/product/user-stories.md` | 四要素与纵向切片关联 |
| 验收标准 | `docs/standards/product/acceptance-criteria.md` | Given-When-Then可测AC |
| 业务分析 | `docs/standards/product/business-analysis.md` | 泳道图口径公式与迁移矩阵 |
| 领域建模 | `docs/standards/product/domain-modeling.md` | 通用语言与状态机聚合 |

PRD 落盘要求：`docs/prd/<KEY>-<slug>.md` 必填章节为背景目标、用户故事、核心业务规则、异常与边界条件、验收标准（Given-When-Then 可测 AC），并显式写出非目标/不在本次范围；PRD 顶部标注 Jira-Key，Jira Issue 描述回填 PRD 路径，实现双向绑定（ADV）。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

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

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [产品需求规范](product-requirements.md)：8条规则，product_manager，requirement-analysis
- [业务流程规范](business-process.md)：8条规则，product_manager，requirement-analysis
- [用户故事规范](user-stories.md)：8条规则，product_manager，requirement-analysis
- [验收标准规范](acceptance-criteria.md)：8条规则，product_manager，requirement-analysis

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：AC-HEALTH：给定目标健康检查，返回 200 且 JSON.status=UP 时成功；401/404/503/DOWN/坏 JSON 失败。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

任务包校验 + AC→测试映射，需求责任人复核。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


