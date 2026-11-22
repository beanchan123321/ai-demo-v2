# vue-review —— 前端 AI 业务逻辑审查（L01-L10）

> 来源：V1 quality-platform/vue-review 移植适配（ADV-127）。规则源内联于 review.mjs（L01-L10 权威表 + v2 standards 条款映射）。
> 形态：Node ESM 调 OpenAI 兼容网关（DashScope 兼容端点），Windows 入口为 vue-review.ps1。

## 适配点（V1 → v2）

| 项 | V1 | v2 |
|---|---|---|
| 前端根 | ai-admin/（硬编码） | FRONTEND_ROOT 环境变量，默认 frontend/ |
| 规则源 | docs/11-quality-platform/12-vue-logic-review.md §2 动态提取 | 内联 review.mjs RULES 段（v2 条款映射） |
| 前端目录不存在 | — | SKIP：exit 0 + findings=[] + meta.status=SKIP（不阻断编排） |
| 入口 | bash vue-review.sh | powershell vue-review.ps1（逻辑同源） |
| 测试生成目录 | ai-admin/tests/unit/generated/<ts>/ | FRONTEND_ROOT/tests/unit/generated/<ts>/ |

## 快速使用

~~~powershell
cd C:/Users/Administrator/IdeaProjects/ai-demo
powershell -NoProfile -File quality/ai/vue-review/vue-review.ps1 review                # 审查 FRONTEND_ROOT 改动面
powershell -NoProfile -File quality/ai/vue-review/vue-review.ps1 review -Req 需求.md   # 带需求文档（L01/L02/L09 判定依据）
powershell -NoProfile -File quality/ai/vue-review/vue-review.ps1 review -Limit 5       # 快速试用
powershell -NoProfile -File quality/ai/vue-review/vue-review.ps1 gen-tests             # 按最近 findings 生成测试（conf≥0.55 且有测试场景）
~~~

## 配置

同 testgen：AI_GATEWAY_* 走 process.env 或 quality/ai/.env.local（gitignored）。

## 产物

`out/<时间戳>/`：findings.json（QD-06 契约：rule/severity/category/confidence/evidence:file:line/scene/suggestion/testScenario）、report.md（P0/P1 优先复核表 + 测试场景清单）、meta.json（模型/tokens/失败调用/SKIP 状态）。

## 纪律

- **advisory 不做门禁（QD-03）**：P0/P1 记 WARN 供人工复核，不阻断交付；AI 结论三分类（真实缺陷/潜在风险/误报）由人工裁决（QD-06）。
- **测试批准红线**：gen-tests 产物只落 generated/ 暂存区，人工批准后才移入正式 tests/unit/，禁止自动写入。
- CLI 按分组（≤3 文件/组）送审，跨分组文件间的逻辑链不追踪——跨文件深查走会话内 agent。
- 无 -Req 时 L01/L02/L09 仅按代码自身证据推断，报告头部显式声明。

