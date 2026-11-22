# Notion MCP 登录与传输层故障处置

- topic: notion-mcp-oauth-and-transport-recovery
- conclusion: OAuth 登录用 --no-browser 模式规避 2 分钟回调窗口；Transport send error 类故障多为服务端瞬时中断，30-60s 间隔重试约 30 分钟内自愈，恢复后先回读抽验再补传
- source: ADV-105/ADV-106 会话（2026-11-22）
- last_verified: 2026-11-22
- class: 工具运维

## 现状

Notion MCP 授权断开后重新登录连续三次超时；同步批进行中「Transport send error / HTTP request failed」持续约 30 分钟，两个会话同时失败，凭据状态（codex mcp list 显示 OAuth）正常。

## 根因

1. codex mcp login notion 默认模式回调监听窗口约 2 分钟，用户未及时点击即超时退出（三次实测）。
2. 传输层报错为 Notion MCP 服务端/网络侧瞬时中断，与本机凭据无关；重登录不能解决，反而丢上下文。

## 结论

1. 登录改用 codex mcp login notion --no-browser：无超时窗口，打印授权链接并等待回调 URL；浏览器在本机时授权完成即自动收到回调（实测无需手动粘贴即 Successfully logged in）。
2. 批前用最便宜的 notion-fetch 探针确认通道；批中遇 Transport send error 不换凭据、不重登录。
3. 重试节奏：30-60s 间隔，约 30 分钟窗口内自愈（本批 12:36→13:05 恢复）；恢复后先回读抽验「已成功回执」的页面（回执成功 ≠ 落库验证），再按备好的 old_str 补传失败页。
4. 失败协议：files.json 条目标 pending + pending_reason，sync.md 记 NOT_RUN 与过程；不伪称已同步，恢复后补记补传段落消项。

## 复用条件

适用于 ai-demo-v2 Notion 同步批（docs/guides/notion-sync-guide.md 流程）中的 OAuth 断签与传输层中断场景；若 codex mcp list 显示未登录先走 --no-browser 登录，若 OAuth 正常但调用失败按重试节奏等待恢复。
