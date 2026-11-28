# GitNexus 代码图谱（ai-demo-v2）

> 来源：V1（IdeaProjects4/ai-demo）已验证的 GitNexus 1.6.12 工具链移植。ADV-127 交付物。

## 用途

基于 AST 知识图谱做代码结构分析：变更影响面（detect-changes）、符号爆炸半径（impact）、
符号 360° 视图（context）、执行流检索（query）。为架构评审、开发自检、变更核验、回归范围
推导提供图谱级证据，替代纯文本 grep 的盲扫。

## 环境事实（2026-11-22 实测）

| 项 | 值 |
| --- | --- |
| CLI 版本 | gitnexus 1.6.12（npm 全局，shim 固定便携 Node 22.23.5） |
| Node 要求 | >=22.18；系统 node 22.14 不可用，封装脚本固定用 D:\data\tools\node22\node.exe |
| 入口链 | 封装脚本固定用 %APPDATA%\npm\node_modules\gitnexus\dist\cli\index.js（与索引 analyzer identity 同源）→ gitnexus.cmd；不走 .gitnexus\run.cjs 自举（其 npx 缓存副本身份不一致，触发 Analyzer identity 哈希竞态） |
| status 耗时 | 30~60s（LadybugDB 图库加载 + analyzer 身份哈希计算）；调用方超时预算须 ≥120s |
| FTS 修复 | 封装脚本运行期前置 C:\Program Files\Git\mingw64\bin 进 PATH（原生库 DLL 依赖）；永久修复可装 VC++ Redistributable |
| 索引位置 | .gitnexus/（analyze 自带 .gitignore 内容 *，不入库） |

## 命令

统一入口：powershell -NoProfile -File scripts/gitnexus.ps1

| 命令 | 说明 | 示例 |
| --- | --- | --- |
| version | 输出 gitnexus 版本号（probe 用） | ... gitnexus.ps1 version |
| analyze | 建/刷新索引（--index-only 纯索引，不写 AGENTS.md/CLAUDE.md） | ... gitnexus.ps1 analyze [-Force] |
| status | 索引新鲜度（up-to-date 输出 [PASS]；过期 WARN 不阻断） | ... gitnexus.ps1 status |
| detect-changes | 变更影响面：-Scope all/staged/unstaged/compare（compare 需 -BaseRef） | ... gitnexus.ps1 detect-changes -Scope all |
| impact | 符号爆炸半径：-Symbol 必填，-Direction upstream/downstream，-File 消歧 | ... gitnexus.ps1 impact -Symbol Sm4Util |
| context | 符号 360° 视图：调用方/被调方/执行流（-Content 附源码） | ... gitnexus.ps1 context -Symbol TokenService |

退出码纪律：

- 0 = 通过（detect-changes 空输出视为 WARN 通过，索引未建/过期时提示 analyze）。
- 2 = 需人工确认（detect-changes 风险级别 HIGH/CRITICAL/UNKNOWN；参数错误同码）。
- 其他非 0 = 底层命令执行失败，透传。

## 纪律条款（自 V1 agents.md 移植）

1. 编辑前 MUST 对目标符号跑 impact，掌握爆炸半径后再动手。
2. 提交前 MUST 跑 detect-changes（scope all），核对受影响执行流。
3. Risk level: HIGH/CRITICAL 时必须人工确认后才继续动代码（封装脚本退出 2 强制暴露）。
4. Risk level: UNKNOWN 视为未解决，不得当低风险处理，须文本复核（TC-02）。
5. 索引过期（status 非 up-to-date）先 analyze 再查询；analyze 与查询不要并发（锁库）。

## 赋能角色

| 执行单元 | 赋能点 |
| --- | --- |
| solution_architect | impact/context 做架构影响面分析与架构审查 |
| java_developer | 改前 impact 自检、提交前 detect-changes 核验 |
| vue_developer | 前端符号 impact/context（frontend/ 建立后生效） |
| code_reviewer | detect-changes 圈定评审范围、context 跨模块评审 |
| ai_test_engineer | impact 输出推导回归测试范围 |
| security_engineer | trace/cypher 攻击路径分析（进阶） |
| main_orchestrator | detect-changes Risk level 辅助任务拆解与风险决策 |

## 与 V1 的对应关系

| V1 | v2 |
| --- | --- |
| node .gitnexus/run.cjs detect-changes --scope all（full-check.sh 段0） | scripts/gitnexus.ps1 detect-changes -Scope all |
| gitnexus status + grep up-to-date（run-all.sh stage_graph） | scripts/gitnexus.ps1 status（内置 PASS/WARN 判定） |
| impact/context 裸 CLI 调用 | scripts/gitnexus.ps1 impact/context（参数透传） |
| post-commit 钩子静默重建索引 | `.git/hooks/post-commit` 已补齐：每次提交后台触发 `scripts/gitnexus.ps1 analyze`（`--index-only`），同时支持显式 `analyze` 命令 |

## 遗留项

- FTS 永久修复：安装 VC++ Redistributable（或所有调用方统一走本封装，运行期已自动前置 PATH）。
- VECTOR 语义检索未启用（exact-scan 降级可用）；需要语义检索时 analyze --embeddings 并接本地 embedding 端点。
- frontend/ 目录建立后建议重新 analyze（增量，耗时短）。
