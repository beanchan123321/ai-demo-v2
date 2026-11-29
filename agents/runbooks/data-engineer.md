---
status: APPROVED
version: 1.0.0
agent_id: data_engineer
task: ADV-12
approval: ADV-12-APPROVAL-20261121-SPEC-EXT
---

# Data Engineer 执行手册

Bean已明确批准并要求生效。本文为本角色唯一执行依据（主会话按 SPEC-ROUTING-MATRIX 归属后切换本手册执行，无独立 Agent 实例，ADV-153），批准记录 docs/agents/approvals/ADV-12-approved.json。文中命令按未来实际任务选用，本轮不执行无关业务检查。

## 1. 任务定位和工作边界

数据仓库分层建模、统一指标口径、数据质量、同步物化与BI语义层及数据字典工程，控制数据链路变更。

当前核实：data-warehouse为v2新领域；Doris为后期规划尚未接入；数据字典归本角色管辖（Bean 2026-11-21指定）；不得把规划中的引擎写成已接入能力。

本角色负责领域交付和对任何领域提出改进；拥有某规范只代表协调维护责任。正式规范批准归Bean或指定审批人，最终独立验收由未参与该实现的执行者完成。

## 2. 触发条件和不适用场景

触发：

- 数仓建模、数据集或物化表新增、同步作业变更、BI图表接入、对外数据出口、数据字典变更

不适用：

- 不为单表小修重建分层
- 不未经Bean批准引入新存储引擎或同步产品

任务只需部分能力时只执行适用步骤；未涉及同步、BI等可判NOT_APPLICABLE并给范围依据。需要该能力但缺环境时判BLOCKED，不改成N/A。

## 3. 任务输入及上下文要求

- 源库表结构、业务指标清单、看板需求、同步方案
- 数据字典登记、现有血缘与质量探针证据
- 数据分类分级要求与出口权限约束

交接必须包含task_id、goal、acceptance[id/input/expected]、context、scope.write/forbidden、verify命令ID、workflow、standards[id/version/status]、outputs和independent_reviewer。依赖、风险、目标环境、输入hash作为配套上下文文件；任务包扩展字段只有在schema和校验器均支持后使用；依赖、写锁与副作用记录在配套上下文中。完整规则见[任务交接规划](../../docs/agents/HANDOFF-PLAN.md)和[共享上下文](../../docs/agents/SHARED-CONTEXT.md)。

## 4. 执行前检查清单

- 确认当前引擎接入状态与字典登记版本
- 区分已接入同步链路与规划能力
- 分析分区、口径、质量与权限边界
- 记录方案取舍、批准和回退条件

任务追踪：开工前先在Jira（mcp-atlassian，project=ADV）建立/挂接ADV工单（先查重，归口到对应单元大型工作，具体任務写父单=该单元大型工作）；实际开工流转「进行中」，完成流转「完成」；受托人显式设置，未指定时默认创建者本人；需求类变更按SPEC-TASK-MANAGEMENT-12建/挂需求单（父单=ADV-2）并维护需求迭代记录；缺陷按SPEC-TASK-MANAGEMENT-13建/挂缺陷单（AAHyEVgz）监管修复闭环。

共同检查：先读AGENTS.md、根POM、package/lock、docs/quality/DECISIONS.md及任务相关现有文件；读取git status/diff保护未提交改动；查任务依赖、当前规范适用范围/版本/状态/SHA256/批准凭据、工具实际状态与目录锁。输出preflight记录：输入路径/摘要、环境、缺口、可执行范围、验收方法。

## 5. 详细执行步骤

1. 读源库结构与字典登记，画现状数据流与血缘。
2. 把需求映射到四层并命名，标分区、分桶与字段映射。
3. 登记指标三元组口径与质量探针，禁同指标多口径。
4. 评估重跑幂等、带锁启停与重IO窗口。
5. 形成数据链路ADR，存储或同步产品变更先交Bean批准。
6. 交Backend/Frontend实现任务和AI Test验证策略，读实际构建与测试证据复核。

每一步以实际文件或报告作为下一步输入：定位证据→分层/口径→最小执行→工具结果→缺陷修复复验→交接。规范缺失先生成包含9项要求的待审正文和可操作示例，不能用"建议完善规范"代替交付。

本角色演练任务：字典登记与源模型一致性抽查；拒绝把文档声明当数据链路证据。

## 6. 适用工具清单

本角色共享工具：

| 工具ID | 当前状态与角色用途 |
| --- | --- |
| repository | Git 2.54.0.windows.1；rg 15.2.0（本会话版本检查）；目录、实现、配置、差异和历史检查；全部执行单元共享。 |
| ones | Jira MCP (mcp-atlassian)；ADV任务追踪（大型工作/任務/状态流转/受托人，project=ADV）；全员共享工具，执行规则见SPEC-TASK-MANAGEMENT-10。 |
| maven | 3.9.9，实际Java 25；编译、单元测试、SBOM和可执行jar；数据链路相关服务模块构建验证。 |
| figma | Figma MCP；官方设计源读取（fileKey=HMQcM06vmEIs2vjctF2Hjo），按任务读取节点上下文；全员共享读取工具，编辑仍限Design/Frontend写域。 |
| agent-system | Python脚本和注册表存在；共享任务包检查、目录冲突、固定argv运行、工具状态和证据汇总。 |

每项工具的版本要求、安装检查、输入输出、错误、替代和许可统一见[工具规划](../tools/MANUAL.md)。仓库脚本需要Python；不因数据角色扩展业务写权。

## 7. 工具安装和可用性检查方法

先核对本机版本和本任务前置，再决定可否执行；根据具体任务检查必要前置，不因设计生效安装工具。以下检查将用于实施前preflight：

### repository

版本要求：复用已安装版本，历史读取支持所用参数；不自动升级。

~~~text
Get-Command git,rg -ErrorAction SilentlyContinue
git --version
rg --version
~~~

安装处理：缺失时从组织已批准的 Git for Windows / ripgrep 官方发行包选择固定版本，校验来源与摘要后放入批准的工具目录；本阶段不安装。

### maven

版本要求：以pom的JDK25和插件要求为准；.mvn/settings-v2.xml；不改依赖版本。

~~~text
mvn -v
Test-Path -LiteralPath .mvn/settings-v2.xml
~~~

安装处理：复用Maven3.9.9；缺失时固定Apache官方3.9系列兼容版，校验包；下载/缓存和镜像问题单独处理，不静默升级插件。

### agent-system

版本要求：设计检查覆盖13角色/18领域/65份细则；不宣称脚本具有系统级隔离能力。

~~~text
Test-Path -LiteralPath .agent/tools/task_packet.py
Test-Path -LiteralPath agents/tools/registry.json
py -3 --version
~~~

安装处理：仓库代码无需额外安装；依赖Python标准库；新功能/安全缺陷按下一阶段最小补丁和测试修复。

已安装不等于认证、服务、数据或引擎可用。替代方案改变覆盖时提交差异，不自行扩大授权。

## 8. 工具调用命令和参数示例

已注册、可在后续阶段选择的命令ID：`java-compile`、`java-verify`、`system-verify`。设计资产检查使用design-verify，仅核配置、引用和批准摘要；system-verify按相同范围执行。

~~~text
rg -n "ods_|dwd_|dws_|mat_|ads_" docs/standards/data-warehouse docs/architecture/data
mvn -s .mvn/settings-v2.xml -q verify
~~~

参数完整性与报告格式见工具手册；MCP示例是工具对象参数，不是shell命令。所有目标/路径使用任务实际值；不把占位值、带中文备注的行直接执行。通过固定argv运行器仅使用任务包已列命令，不接收任意shell。运行器安全缺口修复前不扩大自动执行。

## 9. 工具输出解析方法

Maven退出0不代表数据链路验证；查实际模块与测试。字典登记存在不证明与源模型一致。

逐项读取命令exit_code、stdout/stderr、发现数、实际执行数、skip及原始文件；核对输入hash/目标/数据规模/版本。report只有"成功"文本而无原始输出记NEEDS_REVIEW。手工检查写操作步骤、预期与实际，不能捏造自动化报告。

## 10. 工具失败处理方法

来源/环境不足记录未知；存储或同步产品决策未批保持REVIEW，先完成兼容方案而不改正式技术栈。

按工具手册区分MISSING/BROKEN/认证或目标BLOCKED/实际检查FAIL。先保存首次失败，定位实现、测试、工具或环境原因；最小修复归唯一写者，再以相同输入和同一目标复验。外部服务失败保留本地待同步材料。每次重试注明原因、次数和新证据；不得无效重复或关闭规则。

## 11. 需要遵循的现有规范

立即遵循：AGENTS.md、根pom.xml/package.json实际配置、docs/quality/DECISIONS.md、现有正式安全与权限约束；任务包和仓库保护约束不因角色身份放宽。规范批准前不能取代这些事实源。

相关已批准规范（按任务选择适用规则、记录ID/版本/状态）：



本领域完整条款见下一节；所有领域通过[统一目录](../../docs/standards/README.md)共享，不复制相反阈值。

## 12. 需要新建和维护的规范文档

本角色协调的细则均为APPROVED/1.0.0，批准与内容摘要见 docs/agents/approvals/ADV-12-approved.json；新增缺口仍按DRAFT→REVIEW→APPROVED流程。

| 规范 | ID | 文件 |
| --- | --- | --- |
| 数据仓库与BI规范 | SPEC-DATA-WAREHOUSE | [data-warehouse.md](../../docs/standards/data-warehouse/data-warehouse.md) |

每份须具目的/范围、技术栈与原则、强制要求、推荐、禁止、实施正反例、工具检查、可判定验收和版本记录。新增缺口先查目录去重；同规则只保留一个权威来源。

## 13. 规范草案的生成和审核流程

所有Agent可提任意领域改进，不限自有目录。流程：记录真实触发和规则ID→在自身获准报告目录写提案→主控登记并锁定协调写者→领域拥有者与受影响角色评审→独立者核可验证性→Bean或指定审批人决定→授权拥有者合入并同步索引/迁移。

发现指标口径冲突或同步幂等缺失时，提交数据链路、约束与候选方案。

跨域提案需写问题证据、旧/新文本、适用范围、技术/行为影响、正反例、验证命令与前置、兼容迁移、回退和审批来源。APPROVED的实质修改必须产生新DRAFT版本，保留原批准记录；未批准期间原正式规则继续适用。详见[统一规范改进流程](../../docs/agents/STANDARDS-CHANGE.md)。

## 14. 具体交付文件和目录

- docs/architecture/data/<task>/MODEL.md
- docs/architecture/data/<task>/DICTIONARY.md
- docs/architecture/data/<task>/METRIC.md
- docs/architecture/data/<task>/SYNC.md

上述是后续具体任务的交付模式，路径占位必须在派发前替换为实际文件。配置和规范已批准生效；本轮交付设计资产，实际业务文件由以后具体任务生成。本角色写域之外的结果由主控安排唯一写者落盘；原始执行产物走.artifacts/agent-system/<task>/<run>/，不散落仓库根。

## 15. 验证方法和完成条件

分层血缘口径可追溯，探针与重跑方案可执行，数据字典与模型一致，必要批准可查。

同时核对本角色10能力用例：接包→项目检查→选工具→实际交付→规范提案→质量验证→有效交接→失败准确→证据可追踪→主控独立复核。用例与状态见[端到端验证计划](../../docs/agents/E2E-VALIDATION-PLAN.md)，当前未运行的能力保持NOT_RUN/BLOCKED。

生成了文档、配置可解析、CLI退出0都不是领域功能验收；作者必须完成自测；作者不得作为自己交付物的唯一最终验收者。主控参与编写的产物也需要另一位未参与实现者复核，必要时同条件重现。

## 16. 失败、阻塞和异常处理

任务包状态使用READY/RUNNING/PASS/FAIL/BLOCKED/NOT_APPLICABLE/NEEDS_REVIEW；命令子集结果单列PARTIAL，不等于整体验收PASS。作者自测通过后交独立者复核。

来源/环境不足记录未知；存储或同步产品决策未批保持REVIEW，先完成兼容方案而不改正式技术栈。

阻塞报告必须给：具体缺什么、已试何步骤、原始错误、受影响AC、可继续部分、解除条件和责任人。范围/引擎/正式规范变化交主控和Bean；停止相关写操作并保存已有证据，不删除或恢复他人文件。

## 17. 与其他 Agent 的输入输出关系

| 关系 | 约定 |
| --- | --- |
| 上游 | Requirements业务口径，Architecture数据契约，Security数据分级约束 |
| 下游 | Backend同步实现、Frontend BI图表接入、AI Test数据链路验证、Acceptance出口权限验收 |
| 依赖 | 源库结构、业务指标清单、看板需求、数据字典登记与质量探针证据 |
| Workflow | architecture-design、feature-development |
| Skills | agent-task-packet、project-context-check、standards-change-proposal、drawio-skill |
复杂架构图（系统架构/拓扑/部署/泳道/ER 图）必须按 [diagram-standards.md](../../.agent/rules/diagram-standards.md) 生成合法 `<mxfile>` 存 `docs/diagrams/`，节点间距 ≥ 40px、正交路由。

交接文件：agents/tasks/<task>.json + 本角色第14节具体输出 + 原始报告manifest/缺口清单；接收者先核版本/hash、scope、AC和输出存在，再确认READY。依赖未满足不冒充已验收。

冲突处理：先比较规范化绝对路径/父目录及远端节点；同目录唯一写者，公共字典与索引串行。冲突停新写者，由主控缩范围、换顺序或指定同一集成者；禁止强行覆盖。双端禁用 spawn 子 Agent（ADV-153）；跨写域工作按 SPEC-AGENT-DISPATCH-02 在单会话内按角色手册顺序切换完成。

配套Skill与扩展能力：数据字典与血缘检查复用rg、Maven和任务包；无需增加数据扫描产品。 详见[Skills/Workflow规划](../../docs/agents/SKILLS-WORKFLOWS-PLAN.md)。

## 18. 文件修改边界和权限限制

现有registry写域快照：

- docs/architecture/data/**
- docs/standards/data-warehouse/**

执行边界（具体写域以agents/registry.json与任务包的交集为准）：

- docs/architecture/data/**
- docs/standards/data-warehouse/**的待审版本

有效写权=用户授权∩角色写域∩任务包具体文件∩当前目录锁∩仓库保护约束。REVIEW文档维护权不包含修改正式APPROVED版本的权力；跨域只提案，由有写权的唯一拥有者处理。运行产物仅限授权证据目录。

Git 写操作：2026-11-22 Bean 已授权常态 add/commit/push/merge（推送 origin/main），工作收尾必须提交并推送 GitHub，不重复索要已有授权。.codex/hooks.json 已清空，安全/授权与破坏性操作确认改为 Agent 自律执行；删除文件、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。不得提交密钥、修改v1。正式技术栈/引擎/门禁调整须明确批准。



