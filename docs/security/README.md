# 安全面资产（v2）

本目录承载安全符合性与依赖基线资产，来源为 v1 国网安全规范符合性评审（344 条，蓝线/EPRI219-2024/渗透报告用例三源交叉），由 Bean 于 2026-11-21 明确指示同步到 v2 并按规范变更流程整合。

| 资产 | 说明 | 用途 |
| --- | --- | --- |
| [gw-sec-compliance-matrix.xlsx](gw-sec-compliance-matrix.xlsx) | 源文件：国网 344 条逐条对照与渗透用例底稿（含 344 条 sheet 与 F 列合并条目） | 审计追溯源；不直接引用为规则 |
| [deps-baseline.csv](deps-baseline.csv) | 依赖基线（group,artifact,version,type，表头+292 组件；2026-11-22 随 Boot 4.2 升级重生成，来源为根聚合 CycloneDX BOM target/bom.json，不含 ai.demo 内部模块） | 新增/升级依赖评审对照；按 SPEC-DEPENDENCY-SECURITY-03 执行 |
| [code-security.md](../standards/security/code-security.md) | 代码开发安全规范（v2 九项结构） | COD 全域条款 |
| [project-security.md](../standards/security/project-security.md) | 项目安全规范（v2 九项结构） | PRJ 全域条款 |
| [v1-security-baseline.md](v1-security-baseline.md) | v1 速查版原样留档 | 仅参考，冲突时以 standards 两份为准 |
| [security-audit-20261122-v1iter.md](security-audit-20261122-v1iter.md) | 2026-11-22 V1.0 迭代启动安全审计（配置/凭据/鉴权链/依赖门禁/等保复现核查；P0=0，P1=2，P2=4，P3=4，BLOCKED=Snyk/Trivy） | 本轮安全结论与整改建议，证据档案见 .artifacts |

优先级与冲突裁决：与 v2 security 领域 APPROVED 规范冲突时取更严者；本目录资产不替代 AGENTS.md 与 docs/quality/DECISIONS.md。规范正文见 docs/standards/security/ 两份新增细则（SPEC-CODE-SECURITY、SPEC-PROJECT-SECURITY）。
