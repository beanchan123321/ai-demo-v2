---
name: documentation-sync
description: 实现或规范变更后，在仓库同步实际文档、链接、版本与已授权外部导航，保持单一事实源并准确披露未同步项。
---

# 文档同步

1. 读取 agents/runbooks/tech-writer.md、文档领域正式细则、任务 diff 和原始结果。先列变化的接口/配置/行为/路径/状态及事实来源，未执行结果不能写成通过。
2. 用 rg -n 定位 README、手册、规范索引和 Workflow 中的旧说法；最小修改授权文件，统一技术版本、命令、目录、批准状态和引用。不要从示例推断已存在业务能力。
3. 更新版本记录、迁移说明、批准引用与未完成清单。APPROVED 正文实质变更走 standards-change-proposal；本批已经明确批准的落盘内容无需再问。
4. 运行 py -3 .agents/tools/verify_agents.py 检查 Agent 资产语法、链接、owner、技能/工具/Workflow 与批准摘要；其它文档按任务范围核命令和实现一致性。
5. 外部同步仅在任务授权需要时使用已连接的 Notion/Jira 工具，先读取目标；项目 Notion 仍为 AGENTS.md 的唯一中心，不新建第二中心。写 Notion 前加载官方 Markdown 规范，采用最小定点更新，保留子页。
6. 记录实际远端 URL/返回结果和 warnings；本地更新与远端同步分开，未调用记 NOT_RUN/待同步。权限失败保留本地交付，报告准确阻塞，不声称已同步。

交付：授权文档、更新说明、链接检查、版本和同步记录；文档写权不能推定生产、密钥或其它角色源码写权。
