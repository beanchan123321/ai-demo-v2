# EvoLLM 式混合测试用例生成（本机组件，随 quality/ 入库）

> **定位**：测试用例编写引擎 = EvoSuite（进化搜索）+ zcode LLM（OpenAI 兼容网关）混合。
> **诚实边界**：ASE'26 论文 EvoLLM（Samsung SDS）**未开源**；本组件复现的是其公开混合模式
> （LLM 生成/修复 + 进化搜索 + 自动验证选择），不是该工具本身。
> **审批红线**：AI 生成的测试**永不直写 src/test**，一律落 out/ 暂存，人工批准后才入库（用户指令 §一-9）。

## 快速使用

```bash
cd quality/testgen
bash testgen.sh llm -c com.aidemo.common.result.Result     # LLM 路径（Java 25 可用）
bash testgen.sh evo  -c <FQCN> -cp <classpath>             # EvoSuite 路径（Java≤17 目标类）
bash testgen.sh hybrid -c <FQCN> -cp <classpath>           # 混合：evo 骨架 → LLM 补断言/转 JUnit5
```

## v2 集成说明（ADV-151 移植，源 V1 quality-platform/testgen）

- LLM 网关：本机 zcode 网关 `http://127.0.0.1:18080/v1`（OpenAI 兼容协议），模型 `glm-5.3-flash`（与 Kodus/ocr 同套网关）。
- 凭据：仓库根 `.env.quality.local`（gitignore，不入库），需三键——`AI_GATEWAY_BASE_URL`、`AI_GATEWAY_API_KEY`、`AI_GATEWAY_MODEL_PRIMARY`（此文档只记存在性，不写值）。探测顺序 `.env.quality.local` → `.env`，取首个存在的文件。
- EvoSuite 路径事实约束（2026-11-17 核实，V1 实测沿用）：EvoSuite 1.2.0（2021）后无新版本，**官方不支持 Java 21/25**（GitHub issue #476）；本项目 Java 25（class v69）下官方 EvoSuite 预期 BLOCKED；实际使用 ModernEvoSuite（ASM 9.9，`D:/data/tools/ModernEvoSuite` 本机构建产物，2026-11-17 实测支持 Java 25），官方 EvoSuite 路径按 QD-06 标 BLOCKED 不硬编。
- EvoSuite 产物为 JUnit4 风格；hybrid 模式由 LLM 统一转 JUnit5 + 补业务断言（对齐 TST-01 实质断言）。
- LLM 侧：120s 超时、失败重试 2 次、可降级备用模型（`AI_GATEWAY_MODEL_FALLBACK`）；Token 用量记录在 out/<ts>/meta.json。
- **审批红线重申**：AI 生成测试永不直写 src/test，一律落 out/ 暂存区，人工审阅通过后由开发者自行拷入对应模块 src/test/java；产物编译验证用 `bash testgen.sh verify [outdir]`。
