---
id: SPEC-USER-STORIES
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: product_manager
---

# 用户故事规范

规划对象：Requirements；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

可分派、可评估、可独立交付的用户故事。触发：需求拆分或任务交接。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：已理解REQ、业务流程、设计与依赖。

输出：STORY说明、任务包、依赖和AC。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-USER-STORIES-01 | MUST | 故事采用角色、场景、动作、价值四要素，价值必须可观察 | 故事不是“建表/写组件”等纯实现列表 |
| SPEC-USER-STORIES-02 | MUST | 以完整用户结果做纵向切片，技术子任务归属故事 | 每个切片具备入口和完成结果 |
| SPEC-USER-STORIES-03 | MUST | 故事链接REQ、设计节点、接口契约及适用规范版本 | 来源链接和本地文件存在 |
| SPEC-USER-STORIES-04 | MUST | 记录前置数据、权限、异常、业务边界及验收方法 | 接手者无需猜成功含义 |
| SPEC-USER-STORIES-05 | MUST | 依赖用任务ID和条件表达，不只写“等后端” | 依赖完成能从证据判定 |
| SPEC-USER-STORIES-06 | MUST | 估算区分开发、验证、环境和等待，标识不确定因素 | 估算可解释且不承诺无依据日期 |
| SPEC-USER-STORIES-07 | MUST | 拆分后的任务包写域具体且验收独立，避免多人改同目录 | task_packet校验和冲突检查通过 |
| SPEC-USER-STORIES-08 | MUST | 完成以AC证据和交付物为准，代码存在/提交状态不代表业务完成 | DoD逐项关联原始结果 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 选择最小有价值用户结果，剥离独立后续范围
3. 建立故事和技术子任务的父子依赖与写域
4. 交接前用任务包校验输入存在、命令注册和AC可测
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

故事过大则按用户结果拆分，不能仅按技术层拆出无法验收的孤立故事。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

STORY-HEALTH：作为本地验证者，我要识别真实健康响应，以避免404被判正常；子任务是断言修复、反例回归和独立复查，三者服务同一AC。

### 异常或反例

“开发全部知识管理功能”没有边界；“改一行状态码”没有业务价值与回归标准。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：每个故事具有价值、依赖、范围、可测AC和DoD，所有开发子任务归属明确且不存在重叠写域。

证据目录：.artifacts/agent-system/<task>/user-stories/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/requirement-analysis.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/product/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





