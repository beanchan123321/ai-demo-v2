---
id: SPEC-AGENT-DISPATCH
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: main_orchestrator
---

# Agent 调度规范

规划对象：Main Orchestrator；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

目标分解、执行单元选择、授权调度、并发与冲突控制。触发：用户目标涉及多目录或不同验收能力。责任单元：main_orchestrator；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：用户目标、现有实现、任务依赖、角色注册表及当前会话委派权限。

输出：责任分配表、已校验任务包、目录写锁与依赖图。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-AGENT-DISPATCH-01 | MUST | 按任务所需交付物选择单元，单元选择以 SPEC-ROUTING-MATRIX 路由矩阵为准；主控自做仅限QUICK且交付全部落在主控写域，其余按矩阵派发必需单元，不启动全队。 | 计划中每个参与单元有具体输入/输出/AC；无交付责任不得启动；主控自做对照 ROUTE-03 判据。 |
| SPEC-AGENT-DISPATCH-02 | MUST | 只有用户或适用AGENTS/Skill明确允许时才spawn；不要把工具存在当委派授权。 | 记录授权来源与实际spawn参数，不覆盖默认模型。 |
| SPEC-AGENT-DISPATCH-03 | MUST | 任务交接先落有效JSON，使用具体文件写域，禁止src/**等未来无限范围。 | task_packet.py通过后方可交接。 |
| SPEC-AGENT-DISPATCH-04 | MUST | 将依赖标为前置任务ID；依赖未验收不能把下游结果当最终交付。 | 任务图无循环，前置输出真实存在。 |
| SPEC-AGENT-DISPATCH-05 | MUST | 同一目录同一时刻仅一个写者；公共POM、package、索引串行交接。 | --parallel校验拒绝同目录冲突；冲突先停止新写者。 |
| SPEC-AGENT-DISPATCH-06 | MUST | 派发消息包含任务路径、验收和唯一写域，告知共享工作区、不得回滚他人改动。 | 调度记录和实际修改范围一致。 |
| SPEC-AGENT-DISPATCH-07 | MUST | 子单元失败由主控读取日志再判断重试/改派；不得只转发口头总结。 | 每次重试保留原因、次数和前后证据。 |
| SPEC-AGENT-DISPATCH-08 | MUST | 取消或范围变化时中止相关执行并保留结果；空闲轮询使用合理等待，不连续刷状态。 | 状态与实际Agent运行一致，无遗留写冲突。 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 识别交付责任与可并行独立文件，选择最小参与集合。
3. 校验包后调度，维护写锁、依赖和失败处理。
4. 读取实际文件/退出码/报告，释放写锁并组织独立验收。
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

未知授权不创建子单元；依赖/写域冲突先解决，工具或信息阻塞明确责任与下一步。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

健康修复只需测试执行与独立评审；测试写quality，评审写acceptance报告，主控维护清单。

### 异常或反例

“全部12个一起开始”，且测试和前端同时改同一目录，或以子单元说完成直接判PASS。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、jira、notion。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：所有任务都有唯一责任、无目录冲突、依赖顺序成立，主控可按原始证据重建每个结论。

证据目录：.artifacts/agent-system/<task>/agent-dispatch/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.1.0 · 2026-11-21 · APPROVED · Bean批准路由矩阵闭环（ADV-12-APPROVAL-20261121-ROUTE）：单元选择以SPEC-ROUTING-MATRIX为准，主控自做收窄为QUICK且交付全部落在主控写域。1.0.0 · 2026-11-20 首批细则由Bean明确批准。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





