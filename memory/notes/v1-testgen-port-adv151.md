# V1 testgen 混合单测生成工具移植（ADV-151）

> 来源：2026-11-29 Codex 会话（Bean 指令：V1 测试工具抄到 v2 并分配给对应 agent）| 最后验证 2026-11-29

## 核心结论

1. **V1 三件核查口径**：AI 工具=quality-platform/testgen（EvoLLM 式混合单测生成，v2 缺失→移植）；静态工具=ast-grep（GW-SEC 三件套之一，ADV-127 已全量移植至 quality/security/ast-grep/，条款已重映射 v2 规范→不重复）；JMeter（v2 registry+runbook+quality/jmeter 资产已就绪→不重复）。「v1 只抄不改」原则下先核查再动手，已有资产不重复注册。
2. **testgen 移植落点**：`quality/testgen/`（testgen.sh / llm-gen.mjs / prompts/java-unittest.md / README.md），`.gitignore` 追加 `quality/testgen/out/`。适配点仅两处：llm-gen.mjs 凭据探测顺序 `.env.quality.local → .env`、默认模型 glm-5.3-flash；其余逻辑（120s 超时、重试 2 次、降级备用模型、meta.json 记 Token）原样保留。
3. **LLM 网关**：`http://127.0.0.1:18080/v1` + glm-5.3-flash（与 kodus/ocr 同网关），凭据三键 AI_GATEWAY_BASE_URL / AI_GATEWAY_API_KEY / AI_GATEWAY_MODEL_PRIMARY 落仓库根 `.env.quality.local`（gitignore，不入库）。
4. **角色分配**：ai_test_engineer（主责生成）+ java_developer（自审阶段骨架）双挂载；审批红线=TOML/runbook/MANUAL/registry 四处注入：AI 生成测试永不直写 src/test，一律落 out/ 暂存，人工批准后入库。
5. **验证证据**：冒烟 `bash testgen.sh llm -c com.aidemo.common.auth.InternalAuthToken` 退出 0，glm-5.3-flash 一次成功（prompt 1356 / completion 6167 / total 7523 Token），产物为合法 JUnit5+Mockito 文件；verify_agents.py 1858 项 PASS；detect-changes 0 业务流程影响。

## 关键环境事实

- ModernEvoSuite：本机构建产物 `D:/data/tools/ModernEvoSuite`（ASM 9.9，2026-11-17 实测支持 Java 25）；EvoSuite 官方 1.2.0 不支持 Java 21+（GitHub issue #476），不引入官方版。
- Git Bash：v2 本机无 WSL bash，路径 `C:\Program Files\Git\bin\bash.exe`；testgen.sh 的 cygpath 依赖 Git Bash 环境。
- 冒烟类 FQCN：`com.aidemo.common.auth.InternalAuthToken`（common/target/classes 内真实存在）。

## 已知坑

- verify_agents.py「approved content」检查是真实文件 SHA256 断言（canonical UTF-8/LF），改批准资产后必须轮换 docs/agents/approvals/ADV-12-approved.json 哈希（旧值进 previous_sha256）才回 PASS；counts.tools 数字与工具条目数需同步维护（23→24）。
- testgen.sh 内 verify 模式 classpath 硬编码 v1 的 `common/target/classes` 与本机 Maven 仓库路径，evo/hybrid 模式跨仓库复用时需按目标仓库实际模块 classpath 传 -cp；llm 模式不依赖此路径。
