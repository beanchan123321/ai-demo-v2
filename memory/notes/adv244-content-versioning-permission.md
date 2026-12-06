# ADV-244：内容版本化与接口权限登记分离

> 来源：ADV-244（Story ADV-241，Epic ADV-78） | 首次验证：2026-12-06 | 状态：有效

## 现状

- 提示词、技能 SOP、工具说明、话术、消息收敛到 `ai_agent.ai_content_version`，草稿/发布/回滚/归档留痕到 `ai_content_change_log`；读侧 DB 生效版本优先、缺失回退 `application.yaml`。
- 管理接口 `/api/agent/contents/**` 经 admin-gateway → admin-auth `/api/auth/check` 鉴权，权限码 `agent:content:manage`。
- 全新安装种子 `ops/mysql/init/13-ai-agent-menu-seed.sql` 第 8 节；存量库迁移 `ops/mysql/migration/20261206-agent-content-permission.sql`，两者均为幂等 `INSERT ... WHERE NOT EXISTS`。

## 根因

内容接口 403 不是网关代码问题，而是 admin-auth 按 `sys_permission.api_path` 授权，新接口未登记 `api_path` 即无权限点。菜单和角色都配好也会 403。

另一个易漏点：权限变更后会话权限快照 `auth:permissions:{userId}` 仍是旧值，需要重新登录或按数据库已授予角色刷新快照；不要为此关闭鉴权或写死放行路径。

## 结论

- 新增受保护接口必须同步三件事：`sys_permission`（含 `api_path`）、角色授权、存量库迁移脚本；init 种子与 migration 都要幂等。
- 内容表在 `ai_agent` 库，权限表在 `sys_user` 库，跨库脚本要显式 `USE`，不要假设同库。
- 内容正文放数据库，运行参数（缓存 TTL、审计说明）放 `application.yaml`/Nacos，Java 不保留第二份业务正文。

## 复用条件

任何新增 `/api/**` 受保护接口、或权限口径调整时，按本条目三件套登记并刷新会话快照；若接口前缀变化，迁移脚本与 init 种子必须同时改。
