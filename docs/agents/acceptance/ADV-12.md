# 历史快照说明

以下内容保留前序独立检查时的原始范围、角色数量、规范状态和命令结果，不是本轮批准生效后的当前验收。新批准记录见../approvals/ADV-12-approved.json；本轮纯设计检查见../ACTIVATION-REPORT.md，未把历史子Agent结果用于最终新文件独立通过。

# ADV-12 独立验收报告

日期：2026-11-20，Asia/Shanghai。验收执行者：独立子单元 `independent_acceptance`；任务包：`agents/tasks/ADV-12-ACCEPTANCE.json`。

本报告当前状态 **NEEDS_REVIEW**。报告完成情况、实现验证情况与整套体系最终验收分开；命令退出成功不能自动批准任务。

## 身份与范围

验收者未实现被审查的配置、运行器、健康用例或规范，仅维护本报告。按 `code-review` 技能检查实际文件、原始 manifest、stdout/stderr、测试报告与失败路径；已将发现交主控修复，没有直接修改实现。未运行 Git 写入、删除或生产操作。

审查范围包括十个 Agent 配置及执行手册、统一契约、工具与固定命令注册、规范生命周期、十二 Workflow、任务包校验器、运行器、治理测试和健康误判修复。外部扫描、真实 UI 和新会话配置加载不在已有通过证据中。

## 已独立执行

| 检查 | 实际命令 | 结果与依据 |
| --- | --- | --- |
| 资产关联 | `py -3 .agents/tools/verify_agents.py` | 104 项检查，0 失败，退出 0；原始报告 `.artifacts/agent-system/verify.json`。只证明文件和关联校验。 |
| 任务包与运行器行为 | `py -3 -m unittest discover -s quality/agent-system -p 'test_*.py' -v` | 19 个测试，0 失败，退出 0；包含子集遗漏、缺输出、输入变化及不自动批准任务的四条新增回归。 |
| 健康响应回归 | `node quality/agent-system/health-regression.mjs` | 7 场景符合预期，退出 0；证据 `.artifacts/agent-system/health-regression/1795176735414/summary.json`。每场景发现 1 个真实 Playwright 测试，无跳过。 |

健康正例 `200/application-json/UP` 退出 0；401、404、503、DOWN、坏 JSON、错误内容类型分别使真实健康用例退出 1，外层脚本核对退出码及实际失败数。负例的子命令失败是预期证据，不能解释为全部子命令都通过。

先前的独立资产检查与 15 个初始测试证据保留在 `.artifacts/agent-system/acceptance/`；本表为修复后的独立复跑快照。当前报告仍待主控后续修复和最终全量任务包运行更新。

## 发现、修复与复验

| 编号 | 严重性 | 发现与实际影响 | 当前状态 |
| --- | --- | --- | --- |
| IA-01 | MAJOR | 原运行器只执行 `--commands` 子集即给整个任务 `PASS`，`not_run=[]`；缺失交付文件和 `inputs_unchanged=false` 也不阻止该结论。隔离复现报告：`.artifacts/agent-system/acceptance/runner-reproduction/reproduction.json`。 | 主控已修复，独立重读实现并复跑四条对应行为测试通过。现区分 `run_status`、`task_status`、`PARTIAL`、`COMMANDS_PASS` 与 `NEEDS_REVIEW`；补全 `not_run`、缺输出及输出摘要。 |
| IA-02 | MAJOR | 每条命令只在其结束时比较输入，后续命令或并发编辑可以使早先的输入摘要失效，最终缺少统一复比。 | 已交主控，待修复后独立复验。 |
| IA-03 | MAJOR | 原目标验证只检查显式 `--base-url`；继承的 `E2E_BASE_URL` 会被真实健康命令使用，但不受相同验证，`manifest.target` 仍为空。未进行任何远程网络试验。 | 已交主控，待有效目标检查及记录修复后复验。 |
| IA-04 | MAJOR | 实际应用健康为 200/UP，合法 Actuator 内容类型 `application/vnd.spring-boot.actuator.v3+json` 被仅接受 `application/json` 的新断言误拒。Newman 实际发往 `//actuator/health` 返回 404。 | 已交主控。原始失败 `.artifacts/agent-system/local-runtime/20261120T121226/report.json` 及对应 stdout 保留；待实际服务复跑。 |
| IA-05 | MINOR | `lint-js` 的声明输入未覆盖新 `quality/**/*.mjs`，而实际 ESLint 会扫描此类文件；摘要不可宣称覆盖了所有命令输入。 | 已交主控完善；输入摘要始终不等于依赖、环境或外部服务完整证明。 |

原运行器的假完成问题经过实际隔离复现，不仅根据代码推断。后续边界发现来自实际源码与本地应用失败报告；未通过修改实现或绕过 Hook 来“验证通过”。

## 原始门禁与未覆盖边界

- 全量 `npm run lint:js` 当前退出 1：受保护的 `.codex/hooks/policy_guard.mjs` 有 3 条 `no-useless-escape` 和 1 条 `no-useless-assignment`。原日志：`.artifacts/agent-system/runs/20261120T120349Z-edc94ca1/lint-js.stdout.log`。独立验收没有修改 Hook，没有把局部 ESLint 或其他门禁通过替代全量通过。
- 原始 `java-compile`、`java-verify` 和 `lint-css` 命令及退出码已检查；Surefire 实际 1 个测试，无失败、错误或跳过。当前仓库无 Vue 页面，Stylelint 空输入不能证明 UI 实现或响应式通过。
- 十个配置、十五领域规范和十二 Workflow 已落盘。规范全部 DRAFT；生命周期和批准证据约束存在，未发现自行批准的条目。配置激活状态为 `INSTALLED_PENDING_NEW_SESSION`，不能声称旧运行角色已经热加载。
- 工具探测表区分安装、损坏、缺失与未验证。Maven/JAVA_HOME 使用 JDK25，PATH java 仍有旧 JRE7 问题。Gitleaks、Semgrep、Snyk、Trivy 和 promtool 未提供本轮实际扫描通过证据；不据治理脚本中的简单字面量检查宣称安全审计完成。
- Hook、任务包和运行器是多层约束，文档已声明其不是完整沙箱；未执行禁止操作。运行器固定 argv 也不代表注册表不可被同权限修改。
- 本轮 `apply_patch` 写验收产物目录被现有 Hook 白名单拒绝；未再次转换工具或路径重试该写入。已有获准脚本仍可运行并输出原始证据，拒绝事实保留在会话和 Hook 审计中。
- 最终 DELIVERY、UNFINISHED 和 REAL-TASK-REPORT 仍在主控组装；应在本报告定稿前核对其完整性与失败披露。

## 当前结论

`AC-ACCEPT-1` 的独立检查与如实记录已实际执行，尚待后续修复复验和最终文件核对后定稿。结构校验通过与预期负例有效，不能消除真实服务误失败、证据边界及全量 ESLint 失败。当前整体验收保持 **NEEDS_REVIEW**，不声明整套质量门禁全部通过。

