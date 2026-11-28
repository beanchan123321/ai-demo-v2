# Codex local access 网关 504 排障

> 验证日期 2026-11-28 | 来源 Codex 会话排查 | 适用于 Windows Codex 桌面端 + cockpit-tools 本地网关

## 现状

Codex 桌面端模型请求走 `codex_local_access` provider → `http://localhost:55141/v1/responses`（由 `%LOCALAPPDATA%\Cockpit Tools\cockpit-tools.exe` 监听）。上游模型服务偶发不按时返回首包时，cockpit-tools 返回 504 `Upstream preparation exceeded the opening time limit`。2026-11-28 两次出现：15:46-15:58 多 agent 并发 ultra 时 5 次；22:50 单次 1 个（并发 3 线程）。

## 根因

1. 直接原因：cockpit-tools 网关对上游建连/首包有 opening time limit，上游排队超时即 504；阈值与重试是 cockpit-tools 内部设置（UI 工具名 `codex_local_access_update_timeouts` / `update_timeout_presets` / `update_overload_retry`），不在文件配置里。
2. 放大因素：`~/.codex/config.toml` 的 `codex_local_access` 块 `request_max_retries=0`、`stream_max_retries=0`，Codex 收到 504 不重试直接判失败，agent 表现为掉线。
3. 配置回写陷阱：cockpit-tools 重启/接管 sidecar 时会整体重写 config.toml 的 `codex_local_access` 块（2026-11-28 21:51:01 实测把手工改的 4/10 回写成 0），手工编辑不持久。

## 结论

- 持久修复走 cockpit-tools 界面：本地接入/超时设置里调大 opening/首响应超时、启用 overload retry；config.toml 的 retries 只能当临时兜底，且要在 cockpit 每次重启后重查重补。
- 降低触发概率：多 agent 并发控制在个位数、避免全员 `reasoning_effort=ultra`，可显著减少上游排队超时。
- 诊断路径：`%USERPROFILE%\.codex\logs_2.sqlite` 的 logs 表按 `feedback_log_body LIKE '%status=504%'` 统计，thread_id 维度看并发；`Get-NetTCPConnection -LocalPort 55141` 确认网关进程。

## 复用条件

- Codex 桌面端再次报 `504 Gateway Timeout ... opening time limit` 时直接套用本笔记诊断路径。
- 每次重启 Codex 桌面端或 cockpit-tools 后，检查 `~/.codex/config.toml` 的两个 max_retries 是否被回写为 0。
