# testgen —— AI 单元测试生成（LLM 模式）

> 来源：V1 quality-platform/testgen 移植适配（ADV-127）。**EvoSuite 进化引擎未移植**（V1 本机构建产物 jar，依赖复杂；本目录只保留 LLM 路径）。
> **审批红线（继承 V1 QD-06）**：AI 生成的测试**永不直写 src/test**，一律落 out/ 暂存（gitignored），人工批准后才入库。

## 配置（DashScope 兼容端点，OpenAI 兼容协议）

配置优先级：process.env > `quality/ai/.env.local`（gitignored，不提交）。示例（不要写真实 key 入库）：

~~~text
AI_GATEWAY_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
AI_GATEWAY_API_KEY=sk-xxxx（仅放 .env.local 或环境变量）
AI_GATEWAY_MODEL=qwen-plus
AI_GATEWAY_MODEL_FALLBACK=qwen-turbo
~~~

v2 技术栈 Spring AI 2.1 同样走 DashScope 兼容端点，模型口径可与 application.yaml 对齐（以实际部署配置为准）。

## 调用

~~~powershell
cd C:/Users/Administrator/IdeaProjects/ai-demo
node quality/ai/testgen/llm-gen.mjs --class-source common/src/main/java/com/aidemo/common/util/Sm4Util.java --fqcn com.aidemo.common.util.Sm4Util
# 可选：--out <dir> 自定义输出；--scaffold <file> 提供覆盖线索；--model <id> 单次覆盖模型
~~~

## 产物

- `out/<时间戳>/<Class>LLMTest.java`：生成的测试（暂存区，待人工批准）
- `out/<时间戳>/meta.json`：模型/尝试链/token 用量/时间戳

## 流程约定

1. 生成 → 人工评审（对齐 SPEC-UNIT-TESTS 实质断言口径）→ 编译验证 → 人工批准后移入对应模块 src/test/java。
2. 生成失败重试 2 次后降级 FALLBACK 模型；全部失败退出码 1，attempts 记录在 meta.json。
3. 脚本不自动执行 Maven/测试——编译验证由使用方按任务授权执行。

