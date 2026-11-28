---
id: SPEC-BUSINESS-PROCESS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: product_manager
---

# 业务流程规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

业务状态、参与者及跨系统交互的流程表达。触发：多步骤业务、异步处理或流程改造。责任单元：product_manager；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ、角色矩阵、现有实现与外部依赖。

输出：流程图、状态迁移表、异常/补偿表。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-BUSINESS-PROCESS-01 | MUST | 流程标识唯一，包含开始条件、结束条件、参与者、输入和结果 | 从入口能够走到成功和失败出口 |
| SPEC-BUSINESS-PROCESS-02 | MUST | 每个状态说明允许动作、操作者、前置条件、持久化数据和下一状态 | 状态迁移表无含糊箭头 |
| SPEC-BUSINESS-PROCESS-03 | MUST | 区分同步响应与异步完成，不把已受理当已完成 | 受理/处理中/成功/失败有独立语义 |
| SPEC-BUSINESS-PROCESS-04 | MUST | 重复消息、重试和双击必须定义幂等键、去重范围及副作用 | 重复输入测试只产生约定次数结果 |
| SPEC-BUSINESS-PROCESS-05 | MUST | 定义超时、部分成功、取消、补偿和人工处理，回滚不删除审计 | 失败节点均有可达出口 |
| SPEC-BUSINESS-PROCESS-06 | MUST | 权限及租户检查在可信边界执行，流程图标明检查位置 | 跨租户分支得到明确拒绝 |
| SPEC-BUSINESS-PROCESS-07 | MUST | 并发迁移规定版本检查或原子条件，不允许过期操作覆盖新状态 | 并发竞争至少一个请求被拒绝或串行 |
| SPEC-BUSINESS-PROCESS-08 | MUST | 跨系统交互列出拥有者和一致性边界，不假设本地事务覆盖消息/向量库 | 状态与外部失败的修复方法可操作 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 对照现有代码梳理真实入口与状态
3. 补齐每个节点的失败、超时和重复路径
4. 用正常、重试、并发三条实例逐步走查状态与数据
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

流程冲突回到需求拥有者裁决；禁止通过省略异常节点宣称流程闭环。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

文档导入示例：已受理→解析中→索引中→完成；索引失败保留失败状态和重试凭证，同一导入幂等键不重复计费。此为业务讨论实例，尚未在v2实现。

### 异常或反例

上传HTTP200就显示“已完成”，但解析仍运行，失败后页面没有错误状态。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有状态有唯一含义，非法迁移、重复、超时及补偿有预期结果，示例走查与AC一一对应。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/product/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





