---
id: SPEC-USER-STORIES
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: product_manager
---

# 用户故事规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

可分派、可评估、可独立交付的用户故事。触发：需求拆分或任务交接。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：已理解REQ、业务流程、设计与依赖。

输出：STORY说明、任务包、依赖和AC。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

故事过大则按用户结果拆分，不能仅按技术层拆出无法验收的孤立故事。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

STORY-HEALTH：作为本地验证者，我要识别真实健康响应，以避免404被判正常；子任务是断言修复、反例回归和独立复查，三者服务同一AC。

### 异常或反例

“开发全部知识管理功能”没有边界；“改一行状态码”没有业务价值与回归标准。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：每个故事具有价值、依赖、范围、可测AC和DoD，所有开发子任务归属明确且不存在重叠写域。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/product/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





