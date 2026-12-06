# B12：内容型配置版本化落地（2026-12-06，ADV-244）

> 关联：ADV-244（Story ADV-241） | 上游结论：[B9 Nacos 热更新评估](./B9-nacos-hot-refresh-evaluation-20261206.md) | 契约：[CURRENT.md](./CURRENT.md) §8 | 字段口径：[DICTIONARY.md](../../architecture/data/DICTIONARY.md)

## 1. 目标与边界

B9 的结论是：Agent 提示词、技能 SOP、工具说明、话术与消息属于「业务话术/模板/提示词」，不应依赖 Properties 热更新，而应走数据库版本化。本轮把这条结论落成可用的管理能力：

- 五类内容统一存 `ai_content_version`，新增类型不改表结构；
- 草稿、发布、回滚、归档全流程留痕到 `ai_content_change_log`；
- 读侧优先取生效版本，缺失时回退 `application.yaml`，不阻断对话链路；
- 管理接口走网关鉴权，权限点登记在 `sys_permission`。

不在本轮范围：前端内容管理页面（B4 只补语义角色声明）、多语言消息目录、内容审批流。

## 2. 数据模型

| 表 | 作用 | 关键约束 |
| --- | --- | --- |
| `ai_content_version` | 通用内容版本表（`AGENT_PROMPT` / `SKILL_INSTRUCTION` / `TOOL_DESCRIPTION` / `ANSWER_TEMPLATE` / `MESSAGE`） | `uk_content_version(tenant_id, content_type, content_code, version)`；生成列 `published_guard` + `uk_content_published` 保证同编码最多一个 `PUBLISHED` |
| `ai_content_change_log` | 变更审计流水（`SAVE_DRAFT` / `PUBLISH` / `ROLLBACK` / `ARCHIVE` / `IMPORT`） | 记录 `from_version` / `to_version` / `operator` / `reason` |

Flyway：`api/ai-agent-service/src/main/resources/db/migration/V30__20261206_content_versioning.sql`。种子把现有 `ai_agent.system_prompt`、`ai_skill.instructions_md`、`ai_tool_registry.description` 快照为 v1 `PUBLISHED`，上线前后行为一致；话术与消息不写 SQL 种子，由管理接口从当前绑定配置导入为草稿，避免第二事实源。

## 3. 接口与权限

管理接口统一前缀 `/api/agent/contents`：`list`、`detail`、`save-draft`、`publish`、`rollback`、`archive`、`history`、`import-answer-templates`、`import-messages`、`evict-cache`。

网关鉴权由 admin-auth `/api/auth/check` 按 `sys_permission.api_path` 判定。新增接口必须登记 `api_path`，否则即使角色正确也会 403：

- 权限码：`agent:content:manage`，`api_path=/api/agent/contents/**`，挂在「智能体管理」菜单下；
- 授权角色：SUPER_ADMIN、SYS_ADMIN、COCKPIT_USER，与智能体中心既有权限口径一致；
- 全新安装：`ops/mysql/init/13-ai-agent-menu-seed.sql` 第 8 节；
- 存量库：`ops/mysql/migration/20261206-agent-content-permission.sql`。

权限变更后需刷新会话权限快照（`auth:permissions:{userId}`）：重新登录最稳妥；本轮验证时按数据库已授予的角色刷新了 bean2 的快照，未关闭鉴权、未写死放行路径。

## 4. 配置项

`api/ai-agent-service/src/main/resources/application.yaml`：

| 键 | 作用 |
| --- | --- |
| `ai-agent.content-versioning.cache-ttl-seconds` | 读侧缓存 TTL（默认 30 秒），启动期校验必须 > 0；只兜底多实例发布后的收敛 |
| `ai-agent.content-versioning.import-note` | 导入草稿的审计原因 |
| `ai-agent.content-versioning.sync-note` | 管理保存同步审计原因 |

## 5. 验收证据（2026-12-06）

| 项 | 结果 |
| --- | --- |
| Flyway V30 | 已应用，`ai_content_version` / `ai_content_change_log` 创建成功 |
| 种子 | AGENT_PROMPT 5、SKILL_INSTRUCTION 6、TOOL_DESCRIPTION 49，全部 `PUBLISHED` |
| 唯一性 | 同 `(tenant,type,code)` 的 `PUBLISHED` 重复数 = 0 |
| 全链路冒烟 | `list` / `save-draft` / `publish` / `detail` / `rollback` / `archive` / `history` / `evict-cache` 全部 HTTP 200、业务码 200 |
| 测试内容 | `MESSAGE/codex-smoke` v1→发布→v2→发布→回滚 v1→归档，最终两版均 `ARCHIVED`，未触碰真实业务内容 |
| 回归 | 「今天有多少人登录过系统，他们是谁，访问过什么模块」→ 1 人（bean2）及模块次数；「12月3日有多少异常数据」→ 8 条 |

## 6. 已知边界

- 管理接口暂无前端页面，先用接口验证；页面化时按既有 `POST + JSON Body + @OperationLog` 规范接入。
- 读侧缓存是进程内 TTL 缓存，多实例发布后最迟一个 TTL 周期收敛；需要立即一致时调用 `evict-cache`。
- `ANSWER_TEMPLATE` / `MESSAGE` 的正文来源仍是 `application.yaml`，导入接口只是把当前配置快照为草稿，发布后才成为生效来源。
