---
topic: V1 工具链整合到 v2（ADV-127）
conclusion: V1 工具链按 A/B/C 三分类移植：安全门禁三件套与 GitNexus 图谱已注册生效（23 工具/16 命令），AI 评审工具落 quality/ai/；Kodus 平台/GitLab CI/EvoSuite/OCR 不移植
source: ADV-127 会话（Bean 2026-11-22 指令：参考 V1 工具链含代码图谱整合到当前项目并给不同 agent 赋能）
last_verified: 2026-11-22
class: pattern
---

## 现状

V1（IdeaProjects4/ai-demo）质量工具链盘点：GitNexus 代码图谱（detect-changes/impact/context）、GW-SEC 安全静态门禁（344 条评审转化 12 类规则+基线增量）、ast-grep/Semgrep 双门禁、testgen（EvoSuite+LLM 双模式）、vue-review（L01-L10 前端逻辑审查）、Kody 10 条规则、Kodus 平台（GitLab+Postgres+MongoDB+RabbitMQ 7 容器）、OCR 评审、Sonar。v2 侧 agents/tools/registry.json 原有 21 工具但无安全静态门禁脚本（semgrep 条目留白）与代码图谱能力。

## 根因

V1 工具链与平台强耦合的部分（Kodus 绑定 GitLab webhook、EvoSuite 是本机构建 jar、OCR CLI 依赖全局安装+外部网关）不可直接移植；纯脚本部分（Python 门禁三件套零第三方依赖、Node ESM 工具）与仓库结构解耦但路径/模块名/AI 网关端点需要适配。gitnexus run.cjs 自举机制在 v2 环境回退 npx 缓存副本，与索引 analyzer identity 不同源，触发「Analyzer identity input changed while it was being hashed」竞态。

## 结论

1. 移植判定：纯 Python 门禁三件套（GW-SEC/ast_grep_gate/semgrep_gate）+ 规则文件 = A 类直接移植；testgen(llm 模式)/vue-review = A 类需换 AI 网关端点（DashScope 兼容，AI_GATEWAY_* 环境变量结构保留）；Kodus/GitLab CI/EvoSuite/OCR = C 类不移植；full-check/run-all 编排不整体照搬，按命令拆散注册（security-gates-gwsec、gitnexus-detect-changes）。
2. 落点：security/gates/（security_engineer 写域）、scripts/gitnexus.ps1（devops 写域）、quality/ai/（ai_test_engineer 写域）；治理注册表+MANUAL+批准哈希由 main_orchestrator 串行收口，verify_agents.py 本轮改动零新增失败。
3. GitNexus 三个环境事实：CLI 要求 Node>=22.18（系统 22.14 不可用，须便携 D:/data/tools/node22）；必须用全局 dist 入口而非 run.cjs 自举（同源性）；FTS 原生库需 Git mingw64 bin 前置 PATH（封装已内置）。status 耗时 30~60s，调用方超时预算 ≥120s。
4. 基线纪律：GW-SEC 基线按 v2 现状重建（47 条/87 处存量放行、新增阻断），不继承 V1 数值；整改缩量后 --update-baseline 与代码同批提交（CIC-01）。
5. AI 评审工具红线照搬：产物只落 out/ 暂存区人工批准才入 src/test；findings advisory 不做门禁（QD-03）；frontend/ 未建立时 vue-review 优雅 SKIP（exit 0）。

## 复用条件

- 后续给 v2 接 CI security-static job 时直接引用 security/gates/ 脚本（python 容器可跑，纯标准库）。
- ast-grep/semgrep CLI 安装后各跑一次 scan + gate --update-baseline 激活空基线；激活前 GW-SEC 单独承担静态安全检查。
- frontend/ 目录建立后跑 gitnexus analyze（增量）+ vue-review 自动生效（FRONTEND_ROOT 默认值）。
- kody-rules.md 第 5 条（no-raw-objectmapper）条款待映射：建议 SPEC-JAVA-CODING 增补手工 JSON 条款后回填。
- docs/quality/TOOLCHAIN.md 不在任何角色写域且在本轮Boot批次中被修改，未同步本轮工具清单；后续 tech_writer 收口时补记。
- verify_agents.py 当前 5 项失败均为 data-warehouse 批次存量（DICTIONARY.md/data-warehouse.md/gen-dict-md.ps1 哈希 + SPEC-DATA-WAREHOUSE 元数据），正文单元完成后由主控补算。

## 赋能对照（本轮生效）

| 工具 | 赋能角色 | 用途 |
| --- | --- | --- |
| gitnexus | solution_architect/java_developer/vue_developer/code_reviewer/ai_test_engineer/security_engineer/main_orchestrator | 影响面分析/改前自检/评审范围/回归推导/风险决策 |
| security-gates | security_engineer/code_reviewer | 静态安全门禁（GW-SEC 检查+基线增量） |
| semgrep（接通） | security_engineer/code_reviewer | vue/JS 面规则（CLI 激活后） |
| quality/ai/testgen | ai_test_engineer | LLM 模式单测生成（DashScope 兼容端点） |
| quality/ai/vue-review | ai_test_engineer/vue_developer | L01-L10 前端逻辑审查 |
| quality/ai/kody-rules.md | code_reviewer/ai_test_engineer | 10 条 AI 评审规则源（8 条已映射 v2 规范 ID） |
