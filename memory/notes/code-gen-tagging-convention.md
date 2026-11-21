---
topic: 编码约定
conclusion: AI 生成代码必须打 AI-GEN 标签，含日期/动作/作者/说明；权威定义以仓库根 code-gen-tagging-convention.md 为准
source: code-gen-tagging-convention.md
last_verified: 2026-11-04
class: pattern
---

# AI 生成代码标注约定（AI-GEN 标签）

## 现状

AI 生成/修改的代码必须打标注标签。权威定义是仓库根目录 `code-gen-tagging-convention.md`（v1 AGENTS.md §18 指向），每次以它为准（2026-11-04 核对：已明确要求标签内带修改说明，取代 2026-10-22"不带说明"的口头简化；旧记忆与仓库文件冲突时以仓库文件为准）。

标签格式：

```
//@AI-GEN:YYYY-MM-DD [NEW|MOD|FIX] by [GLM] CHB - 简短修改说明
```

## 根因

便于追溯代码来源与变更时间；标签规则经历过一次口径演进，必须以仓库内权威文件为单一事实源，避免旧口头约定残留。

## 结论

- 每次修改把日期更新为当日；每个文件只保留一个自己的标签（Vue 顶部可垂直堆叠多条历史标签共存）。
- 修改说明直接写在标签行内，简短描述本次改动。
- 位置：文件首行（Vue 用 `<!--AI-GEN:...-->`；Java/JS 在 package/import 之前；XML 在 `<?xml?>` 之后）。
- 他人标签保留原位，不覆盖不删除（项目里存在 `by [GLM] ZR` 等历史标注）。
- 换行符跟随文件现状（项目多为 CRLF），保留 BOM。
- Bean 的身份写 **CHB**（git 作者名 Bean，beanchan@humansa.com.cn）。

## 复用条件

- 任何引入 AI 辅助编码、需要区分人写/AI 写代码的项目；v2 若沿用该约定，先确认 v2 仓库是否有同名权威文件再执行。
