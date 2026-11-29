---
id: SPEC-AGENT-DISPATCH
status: APPROVED
content_status: COMPLETE
version: 1.2.0
owner: main_orchestrator
---

# Agent 调度规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

目标分解、执行单元选择、授权调度、并发与冲突控制。触发：用户目标涉及多目录或不同验收能力。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：用户目标、现有实现、任务依赖、角色注册表及当前会话委派权限。

输出：责任分配表、已校验任务包、目录写锁与依赖图。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-AGENT-DISPATCH-01 | MUST | 按任务所需交付物选择单元，单元选择以 SPEC-ROUTING-MATRIX 路由矩阵为准；主会话自做仅限QUICK且交付全部落在主控写域，其余按矩阵归属单元并按 agents/runbooks/<unit>.md 手册在单会话内切换执行，不启动全队。 | 计划中每个参与单元有具体输入/输出/AC；无交付责任不得启动；主控自做对照 ROUTE-03 判据。 |
| SPEC-AGENT-DISPATCH-02 | MUST | 禁止 spawn 子 Agent / invoke_subagent（2026-11-29 ADV-153 Bean 指令：多 Agent 并发压垮 LLM 网关且 Antigravity 子 Agent 4 倍计费）；跨写域工作以任务包约束，在单会话内按角色手册顺序切换完成。 | 交付摘要无子 Agent 记录；跨写域交接有任务包与角色切换记录。 |
| SPEC-AGENT-DISPATCH-03 | MUST | 任务交接先落有效JSON，使用具体文件写域，禁止src/**等未来无限范围。 | task_packet.py通过后方可交接。 |
| SPEC-AGENT-DISPATCH-04 | MUST | 将依赖标为前置任务ID；依赖未验收不能把下游结果当最终交付。 | 任务图无循环，前置输出真实存在。 |
| SPEC-AGENT-DISPATCH-05 | MUST | 同一目录同一时刻仅一个写者；公共POM、package、索引串行交接。 | --parallel校验拒绝同目录冲突；冲突先停止新写者。 |
| SPEC-AGENT-DISPATCH-06 | MUST | 派发消息包含任务路径、验收和唯一写域，告知共享工作区、不得回滚他人改动。 | 调度记录和实际修改范围一致。 |
| SPEC-AGENT-DISPATCH-07 | MUST | 子单元失败由主控读取日志再判断重试/改派；不得只转发口头总结。 | 每次重试保留原因、次数和前后证据。 |
| SPEC-AGENT-DISPATCH-08 | MUST | 取消或范围变化时中止相关执行并保留结果；空闲轮询使用合理等待，不连续刷状态。 | 状态与实际Agent运行一致，无遗留写冲突。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 识别交付责任与可并行独立文件，选择最小参与集合。
3. 校验包后在单会话内按依赖顺序切换角色执行，维护写锁、依赖和失败处理。
4. 读取实际文件/退出码/报告，释放写锁并组织独立验收。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

禁止 spawn 子 Agent（DISPATCH-02）；依赖/写域冲突先解决，工具或信息阻塞明确责任与下一步。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

健康修复只需测试执行与独立评审；测试写quality，评审写acceptance报告，主控维护清单。

### 异常或反例

“全部12个一起开始”，且测试和前端同时改同一目录，或以未实际执行的角色手册名义虚报完成。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有任务都有唯一责任、无目录冲突、依赖顺序成立，主控可按原始证据重建每个结论。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

1.2.0 · 2026-11-29 · APPROVED · Bean指令双端禁用子 Agent（ADV-153）：DISPATCH-01/02 改单会话角色切换口径。1.1.0 · 2026-11-21 · APPROVED · Bean批准路由矩阵闭环（ADV-12-APPROVAL-20261121-ROUTE）：单元选择以SPEC-ROUTING-MATRIX为准，主控自做收窄为QUICK且交付全部落在主控写域。1.0.0 · 2026-11-20 首批细则由Bean明确批准。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





