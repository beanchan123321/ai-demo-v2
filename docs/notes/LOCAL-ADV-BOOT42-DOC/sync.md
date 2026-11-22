# LOCAL-ADV-BOOT42-DOC 同步与交付记录

日期：2026-11-22；执行单元：tech_writer；父单：ADV-84（主任务 ADV-104）。

## Jira 状态

- 2026-11-22 主控回补：本批次已建 ADV-121（任務，parent ADV-84，labels unit-tech_writer），由主控统一流转状态；原会话因 Atlassian MCP 工具面缺失按 SPEC-TASK-MANAGEMENT-10 离线回退的 LOCAL-ADV-BOOT42-DOC 号就此收口。

## 本轮实际改动（文件清单）

- AGENTS.md：技术栈表更新至 Boot 4.2 口径（Boot 4.2.0 / SC 2026.0.0 / SCA 2025.1.0.0 风险标注 / Spring AI 2.1.0 / Milvus SDK 2.6.28 / MyBatis 4.1.0）；表头注明升级记录位置。Hook 移除说明等其他段落未动。
- references/tech-stack.md：版本表同步；修正两处过期"单模块"表述为多模块实态（common/api/gateway、各模块包名与启动类）。
- docs/standards/**/*.md：76 份规范文件版本基线定点更新（行 23 样板 59 处、STANDARD 头部 17 处、technology-selection 规则 -05、code-security 专项），由脚本 dry-run 统计后落盘；历史记录与 AI-GEN 注释清理改动未触碰。
- docs/agents/AUDIT.md、docs/agents/SHARED-CONTEXT.md：顶部各加一行"2026-11-22 版本基线已更新"过时标注，正文保留时点记录。
- docs/standards/catalog.json、docs/standards/index.json、docs/agents/approvals/ADV-12-approved.json：同步重算受影响 sha256（catalog 60 项、index 17 项、assets 78 项），previous_sha256 追溯链保留，approved 内容摘要与文件实态恢复一致。
- docs/architecture/boot42-upgrade/CURRENT.md：新建升级记录（版本矩阵、变更点、Jackson 3 收口决策、SCA 风险、验证状态=回归验证进行中、待办含 deps-baseline.csv 重生成条件）。

## 明确不改

- pom.xml、全部 Java 代码（升级会话所有物）；docs/quality/TOOLCHAIN.md 的 jacoco 0.8.13（code_quality 写域，移交主控）；deps-baseline.csv（等 dependency:tree 实证）；memory/notes、docs/agents/jira-sync/*、docs/notes/notion-sync/*（并行改动保留）。

## 验证

- `py -3 .agents/tools/verify_agents.py`：改动前基线 PASS（1737 checks），改动后复跑 PASS（1737 checks, failed 0），批准资产哈希链一致。
- 规范残留扫描：docs/standards 内旧版本表述 0 命中（Boot4.1.2 / 单模块 / 2025.1.2 / springdoc 3.0.0 等口径均清）。

## 未覆盖与移交

- Jira 建单与流转（NOT_RUN，见上）；TOOLCHAIN.md JaCoCo 版本行（移交 code_quality/主控）；Notion 远端同步（未授权触发，NOT_RUN）；mvn verify 回归结果（ADV-104 主控补录 CURRENT.md 第 4 节）。
