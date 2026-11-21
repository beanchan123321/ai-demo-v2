---
topic: notion-fullbody-exception
conclusion: Bean 指定模块文档全文进 Notion 属用户指示例外，不视为修改 notion-sync-guide 机制
source: ADV-35 会话（2026-11-21 Bean 原话「这些文档可以存在notion」）
last_verified: 2026-11-21
class: workflow
---

# Notion 全文发布例外（Bean 指定）

## 现状

docs/guides/notion-sync-guide.md 默认「Notion 只放索引，正文仅仓库」。

## 根因

模块级产品/技术文档是 Bean 明确要求「存 Notion」的内容，用户指示优先于既成机制口径。

## 结论

产品/技术文档以完整正文子页发布到 01/02 分区属例外执行：2026-11-21 发布 6 页（01 分区 1 页产品文档，02 分区 5 页技术文档），全部草稿态，待 ADV-39 独立验收后定稿；同步台账见 docs/notes/notion-sync/sync.md 与 files.json（mode=full_body 标记）。后续同类内容默认仍走索引口径，除非 Bean 再次指定。

## 复用条件

遇到「文档要存 Notion」类明确用户指示时，按本例外执行并留痕；无明确指示时维持索引口径。
