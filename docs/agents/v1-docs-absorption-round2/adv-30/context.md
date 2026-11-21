# ADV-30 任务包：v1 07-quality-security/PERFORMANCE_TEST 条款复核与 SPEC-PERFORMANCE-TESTING 评估

- 日期：2026-11-21；执行单元：main_orchestrator 子任务（/root/adv30_perf_testing）；execution_mode：STANDARD（单文件条款复核 + 1 份 DRAFT 提案评估，产物限定单目录，无业务实现改动）。
- 父任务：ADV-27（Epic「V1 文档全面吸收（第二轮）」）；本单：ADV-30 性能测试方向吸收。

## goal

对 v1 仓库 docs/07-quality-security/PERFORMANCE_TEST.md（PFT-01~04，共 4 条强制条款 + 1 份进行中问题清单 + 1 张高频陷阱表）逐条复核，给出吸收 / 参考 / 不迁移的逐份判定、理由，并与 v2 testing 域现有 10 份细则及 performance 域总则做重叠/增量对照；若增量成立，按 docs/agents/STANDARDS-CHANGE.md 九项结构起草 SPEC-PERFORMANCE-TESTING 完整 DRAFT 提案。

## AC

- AC-1：v1 源文件（PERFORMANCE_TEST.md，单份文件）全部条款 PFT-01~04 有逐条判定（去向 + 理由），其引用的进行中问题清单与高频陷阱表逐项给出迁移口径，落 disposition.md。
- AC-2：判定对照 v2 现状：docs/standards/testing/ 全部 10 份细则 + STANDARD.md 逐份抽读，performance/STANDARD.md（PERF-01~10）全文核对交叠；确认「性能口径无细则覆盖」基于文件证据而非第一轮分区结论。
- AC-3：若增量成立，DRAFT 提案（提案头 + 九项结构候选正文完整）落本目录，含 p50/p95/p99 与吞吐/错误率口径、回归触发清单等可迁移条款；建议领域归属 performance（owner ai_test_engineer，agents/registry.json 唯一写域依据）；不修改任何 APPROVED 规范正文。
- AC-4：v1 环境绑定（26/29 演示服务器、SM4 加密链路、CDC/SeaTunnel 快照、1.29 biadmin 历史基线数值、AGENTS.md §13 问题清单、AGENTS.md §13.1 具体模块任务）已剥离或改为注记，保留可迁移工程规则。
- AC-5：不做 git 写操作、不删除文件、不触碰本目录以外的他人文件；py -3 .agents/tools/verify_agents.py 通过（只读校验，退出码与输出记录于 disposition.md 自测记录）。

## 输入摘要

- 源文件（v1，严格只读，1 份）：docs/07-quality-security/PERFORMANCE_TEST.md（v1.0，2026-11-16；文档码 PFT；4 条强制条款 + 2 张清单表）。注意：任务描述写 PERFORMANCE_TEST 目录，实际为单文件，已按实际路径执行。
- 分区级基线（docs/agents/v1-docs-absorption/README.md 第 2 节）：07-quality-security/PERFORMANCE_TEST 判「C：p50/p95/p99 加吞吐错误率口径、回归触发清单；待决 C 级候选；v2 performance 仅总则无细则，建议后续补 SPEC-PERFORMANCE-TESTING」。
- v2 对照规范（APPROVED，逐份抽读）：testing 域 10 份细则 + STANDARD.md、performance/STANDARD.md（PERF-01~10）。
- registry 归属：performance 域写权唯一归属 ai_test_engineer（agents/registry.json）；architecture 与 deployment 域也将 performance 列入 standards 关联，提案交叉引用据此设计。
- 工作区：git status 存在他人进行中改动（.codex/hooks、adv-25、jira-sync、ADV-16-EXPSYNC 等），本单全部产物限定在 docs/agents/v1-docs-absorption-round2/adv-30/；主控的 round2/context.md 与 adv-28/ 未触碰。

## 执行记录

- 2026-11-21：读取 v1 PERFORMANCE_TEST.md 全文并条款清点（PFT-01~04）；逐份抽读 testing 域 10 份细则与 STANDARD.md、performance/STANDARD.md 核对交叠；产出 disposition.md 与 DRAFT 提案 ADV-30-SC-001；verify_agents.py 退出码与输出见 disposition.md 自测记录。

## 未决点

1. 提案编号 ADV-30-SC-001 为本单暂定编号，最终编号与目录登记由主控统一去重（ADV-28~34 并行提案可能产生同类编号）。
2. v1 AGENTS.md §13.1 问题清单是 v1 进行中修复任务，属环境绑定执行资产，不迁移正文；其中暴露的工程模式（深分页、大字段裁剪、COUNT 截断、显式超时、资源错峰）已提炼进提案条款。
3. 提案批准仍需域 owner（ai_test_engineer）复核与 Bean 批准，方可写入 docs/standards/performance/ 并更新 catalog/index。
