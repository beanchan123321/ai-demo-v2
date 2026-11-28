---
id: SPEC-TECHNOLOGY-SELECTION
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 技术选型规范

规划对象：Architecture；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

新库、工具和架构替代的比较与准入。触发：现有能力不能满足已确认需求。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：需求缺口、当前版本/许可证、兼容矩阵。

输出：选型记录、最小验证、成本风险和批准来源。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TECHNOLOGY-SELECTION-01 | MUST | 优先根POM/package和既有工具，证明缺口才提出新选型 | 有复用评估而非偏好陈述 |
| SPEC-TECHNOLOGY-SELECTION-02 | MUST | 比较功能、兼容性、维护、许可证、资源、迁移和回退成本 | 候选用同一评价维度 |
| SPEC-TECHNOLOGY-SELECTION-03 | MUST | 版本从当前项目和官方来源核验，来源无法访问标未核验 | 记录来源日期和实际版本 |
| SPEC-TECHNOLOGY-SELECTION-04 | MUST | 新增Java版本统一properties/dependencyManagement，不在使用处散写 | POM diff无重复版本 |
| SPEC-TECHNOLOGY-SELECTION-05 | MUST | 验证JDK25/Boot4.2.0/AI2.1兼容，不沿用旧教程命令 | 最小POC实际编译运行 |
| SPEC-TECHNOLOGY-SELECTION-06 | MUST | 工具安装、授权、网络和许可证分开检查 | 安装成功不冒充许可批准 |
| SPEC-TECHNOLOGY-SELECTION-07 | MUST | 变更正式技术栈需Bean批准后同步AGENTS/POM与决策 | 批准有可追踪来源 |
| SPEC-TECHNOLOGY-SELECTION-08 | MUST | 选型实验在明确范围运行，不写生产配置或提交凭证 | 产物和环境可复验 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 给出可量化缺口并检查现有能力
3. 按统一矩阵评估候选并做最小真实验证
4. 提交ADR与回退代价，在批准前保留原选择
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无可访问来源或POC失败记录限制；不得将推荐版本直接写成现有基线。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

选型记录指出原生MyBatis已满足查询需求，因此不引入MyBatis-Plus；若确有缺口，列SQL和性能证据提交评审。

### 异常或反例

“行业流行所以升级”且无兼容、许可证或回退证据。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-compile、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：每个新增选择有需求证据、比较、POC、成本和批准；无新增依赖也有复用结论。

证据目录：.artifacts/agent-system/<task>/technology-selection/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/architecture-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/architecture/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





