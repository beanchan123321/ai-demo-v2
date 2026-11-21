# Agent 执行体系搭建经验（ADV-12 体系，2026-11-20 ~ 11-21）

最近更新：2026-11-21

一句话摘要：13 个执行单元 + 9 个仓库 Skill + 12 类 Workflow + 21 项工具手册已配置生效，交付按 QUICK/STANDARD/FULL 三档分级，工具与角色业务能力在使用前按需核实。

## 核心结论

- 体系规模以 agents/registry.json 为准：13 个执行单元（planning_objects=13），含 2026-11-21 新增的 data_engineer（数据字典归其管辖）；controller / independent_acceptance 为 DEPRECATED 别名模式，不再作为独立单元引用。
- 交付分三档（docs/agents/DELIVERY.md）：QUICK 只报告变更摘要和一项检查；STANDARD 报告文件、针对性验证和风险；FULL 才提交完整报告、原始证据、独立验收和未完成清单。
- 设计静态验证 1353 项通过、Hook 21 项通过、限定 ESLint 通过、9 个 Skill 格式通过；原始报告在 .artifacts/agent-system/（docs/agents/DELIVERY.md）。
- 工具现状：21 项工具的检查/调用/参数/输出/失败/许可见 agents/tools/MANUAL.md；工具安装、认证与目标状态使用前按需核实，配置生效轮不全量 probe（docs/agents/UNFINISHED.md）。
- 环境事实（docs/agents/SHARED-CONTEXT.md 已核实段）：Maven settings-v2 与 JAVA_HOME 的 JDK 可用；PATH java 损坏；run_task.py 输入覆盖不全，Java 资源、settings、治理 mjs 等依赖必须补齐。
- 自定义 Agent 配置在下一次实例化时读取新 TOML，运行中的实例不宣称热加载（agents/registry.json 各角色 runtime_loading=NEXT_INSTANTIATION）。

## 关键决定

- 13 单元体系（新增 data_engineer，数据字典归其管辖）：Bean 2026-11-21 明确批准，来源与范围记录于 agents/registry.json 的 approval 字段及 docs/agents/approvals/ADV-12-approved.json。
- 三档交付模式：已从"每任务默认完整任务包 + 全量探测 + 独立验收"改为按影响面选档（docs/agents/UNFINISHED.md 流程复杂度行）。
- 12 单元共享一个事实集：任务上下文落 docs/agents/<task>/context.md，输入摘要落 .artifacts/agent-system/<task>/<run>/inputs.json，不维护 12 套互不一致的项目介绍（docs/agents/SHARED-CONTEXT.md，状态 APPROVED）。

## 易错点

- 单元数量口径漂移：AGENTS.md 写"12 个执行单元"，docs/agents/DELIVERY.md 与 docs/agents/SHARED-CONTEXT.md 也写 12，均为 data_engineer 加入前的历史口径；当前权威为 13（agents/registry.json；docs/notes/notion-sync/sync.md 记录 Notion 07 区已更新 10→13）。引用数量先查 registry.json。
- 共享快照两个必落点：任务 context.md 与 inputs.json 缺一不可；规范列表多于一份时记录精确版本，不只写"最新规范"（docs/agents/SHARED-CONTEXT.md 快照内容表）。
- HEAD 相同不等于输入相同：HEAD 一致仍可能有本地变更，要核相关文件 SHA256 与未提交改动归属；目标或断言变化后旧 PASS 不可复用（docs/agents/SHARED-CONTEXT.md 数据表）。
- 工具 snapshot 只反映采集时状态，缺前提不得写"已通过"；只读到摘要不能声称已读原文（docs/agents/SHARED-CONTEXT.md）。
- 旧项目记忆中的远端服务器、K8s、业务模块及部署状态只是历史背景，不视为 v2 环境；对无关生产连接和凭据不读出、不复制（docs/agents/SHARED-CONTEXT.md）。

## 相关文件

- [docs/agents/DELIVERY.md](../../agents/DELIVERY.md)
- [docs/agents/SHARED-CONTEXT.md](../../agents/SHARED-CONTEXT.md)
- [docs/agents/UNFINISHED.md](../../agents/UNFINISHED.md)
- [agents/registry.json](../../../agents/registry.json)
- [agents/tools/MANUAL.md](../../../agents/tools/MANUAL.md)
- [docs/agents/approvals/ADV-12-approved.json](../../agents/approvals/ADV-12-approved.json)
- [docs/standards/orchestration/agent-dispatch.md](../../standards/orchestration/agent-dispatch.md)

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
