# 日常开发代码图谱定位与分级质量检查

- 日期：2026-11-27
- 结论：日常开发优先用 GitNexus 图谱快速定位调用链与影响面，并用 `Quick / Standard / Full` 三档质量门禁替代每次全量 7 步长耗时检查；提交时 `.git/hooks/post-commit` 自动后台刷新图谱，SBOM 迁至 GitHub Actions。

## 1. 代码定位与图谱同步

- **定位与改前影响面**：
  - `powershell -NoProfile -File scripts/gitnexus.ps1 context -Symbol <name>`：查看符号定义、调用方/被调方与所属执行流。
  - `powershell -NoProfile -File scripts/gitnexus.ps1 impact -Symbol <name> -Direction upstream`：评估改动爆炸半径。
  - `powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all`：核对当前工作区改动影响的执行流与风险等级。
- **自动同步**：`.git/hooks/post-commit` 在每次 `git commit` 后后台调用 `scripts/gitnexus.ps1 analyze`（`--index-only` + `D:\data\tools\node22\node.exe` + `mingw64\bin` PATH）；未提交改动如需立即刷新，运行 `npm run graph:analyze`。

## 2. 分级质量检查（Quick / Standard / Full）

入口：`scripts/quality-run-all.ps1`（报告落 `.artifacts/quality-reports/summary.md`）。

| 模式 | 命令 | 适用时机 | 关键行为 |
| --- | --- | --- | --- |
| Quick | `npm run quality:quick` | 日常小量开发 | 按 `git status` 自动增量：GW-SEC + 改动文件 `ast-grep` + 受影响模块 `-T 1C test-compile` + 有前端改动跑 Lint + 有治理改动跑 `verify_agents.py`；跳过 GitNexus/Semgrep/单测/Sonar |
| Standard | `npm run quality:standard` | 提交 / PR 前 | `GitNexus detect-changes` + 安全三件套（GW-SEC + ast-grep + Semgrep）+ 受影响模块 `mvn test` + 前端 Lint + `verify_agents.py` |
| Full | `npm run quality:all` | 发布 / 验收前 | 完整 7 步（含全量 `mvn verify` + `vue-review` + SonarCloud） |

## 3. 本轮环境与基线要点

- **SBOM**：已迁至 `.github/workflows/sbom.yml`（GitHub Dependency Graph API），根 `pom.xml` 默认 `<cyclonedx.skip>true</cyclonedx.skip>`，本地如需产出加 `-Dcyclonedx.skip=false`。
- **安全三件套**：已装 `ast-grep 0.51.3`（npm 全局）与 `semgrep 1.187.0`（Python 3.13 Scripts）；`quality/security/check_code_security.py`、`ast_grep_gate.py`、`semgrep_gate.py` 已修复路径/参数问题并激活基线；PowerShell 5.1 生成 JSON 报告须用 UTF-8 无 BOM 写入，避免 `ast_grep_gate.py` 解码报错。
- **ESLint**：根 `eslint.config.js` 忽略 `**/target/**` 与 `web/**`（`web/` 走独立 `web/eslint.config.js`）。
- **外部凭据**：`vue-review` 缺 `AI_GATEWAY_API_KEY`（`quality/ai/.env.local`）时记 `SKIP`；SonarCloud 需 `.env.quality.local` 有效 `SONAR_TOKEN`。
