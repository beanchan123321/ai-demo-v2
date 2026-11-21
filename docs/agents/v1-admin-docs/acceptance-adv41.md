# ADV-41 独立验收报告：管理端文档三分法重构（requirements / product-scheme / 技术指标修订）

- 验收人：acceptance 独立单元（未参与 ADV-41 三份新增/修订产物的撰写）
- 验收日期：2026-11-21
- 验收方法：直接读取 drafts 全部 7 份文档、acceptance.md（ADV-39 已验证事实）、inventory/*.md，并对技术指标与 AC 数值回读仓库代码/DDL/种子 SQL 定论；未启动服务、未运行业务命令
- 写域：仅本文件（docs/agents/v1-admin-docs/acceptance-adv41.md），未做 git/Notion/Jira 操作

## 1. 结论

**PASS WITH NOTES**

三分法边界总体成立、引用闭环 14 条中 13 条一致、技术指标章节 5/5 补齐且抽查 20 个数值全部与代码一致、AC 数值抽查 8 条全部与 acceptance.md 已验证事实一致。发现 5 处不一致（2 处 P2、3 处 P3），均不构成阻断：REQ-04 引用 AC-08 归属与索引表冲突、gateway GlobalFilter 计数 9 与代码 8 不符、log 库表数口径（5 vs 6 含调度槽）、两份文档遗留编辑残留、5 份技术文档无变更记录章节。

## 2. 三分法边界核查

| 对象 | 应含 | 不应含 | 核查结果 |
| --- | --- | --- | --- |
| drafts/requirements.md（REQ-01～REQ-14） | 背景（§2/§4）、要求（§5/§6）、模块范围（§7） | 功能方案细节、技术实现 | 通过：全文无 SM4/BCrypt/JWT/Redis/RocketMQ/MySQL/MyBatis/Spring/EasyExcel/Lua 等技术选型词命中；性能数值明确排除（§3.2） |
| drafts/product-scheme.md（US-01～US-18 / AC 54 条） | 功能（§3）、用户故事（§4）、AC 索引（§5） | 技术选型、技术指标 | 通过：无 SM4/JWT/Redis/RocketMQ/MySQL 等词命中；仅 §3.8「哈希链」1 处属防篡改行为描述（NOTE，建议措辞为「防篡改审计记录」）；§6 明确非功能指标归需求文档 |
| 5 份技术文档 | 「技术指标」章节补齐 | — | 通过：5/5 章节（api §7 / auth §6 / log §6 / gateway §7 / common §6），指标表行数 25/24/22/21/21（均 ≥15 行），逐行含「出处」列 |

## 3. 技术指标抽查（每份 4 个，对照代码）

### 3.1 tech-admin-api.md（4/4 一致）

| 指标 | 文档值 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| 防爆破锁定 | 连续失败 5 次锁 30 分钟 | SysUserServiceImpl.java:69-71（MAX_LOGIN_FAIL_COUNT=5 / LOCK_DURATION_MINUTES=30） | 一致 |
| IP 限速 | 15 分钟 20 次、用户不存在也计数 | SysUserServiceImpl.java:75-77 + SEC-027 注释 | 一致 |
| Refresh/快照 TTL | Refresh 7d、快照 7d 滑动 | TokenService.java:52/58（PERMISSION_EXPIRE_DAYS=7 / REFRESH_TOKEN_EXPIRE_DAYS=7） | 一致 |
| 分页钳制 | DTO ≤200、SQL ≤500 | BasePageQuery.java:47、PageBounds.java:19 | 一致 |

### 3.2 tech-admin-auth.md（4/4 一致）

| 指标 | 文档值 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| Refresh 轮换 TTL | 7d | AuthService.java REFRESH_TOKEN_TTL_DAYS=7 | 一致 |
| Access 默认有效期 | 24h（86400000ms） | SecurityProperties.java:133 | 一致 |
| /check 请求体约束 | path ≤500、method ≤16 | AuthCheckRequest.java @Size(max=500/16) | 一致 |
| 401 审计限速 | 同 ip+path 每分钟 1 条、path 截 120 | AuthController.java:174-176 | 一致 |

### 3.3 tech-admin-log.md（4/4 一致，另见表数口径偏差 §7-3）

| 指标 | 文档值 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| 消费批拉取 | 50（三类一致）、重试 3 | UserOperationLogConsumer.java:54/49、OperationExceptionLogConsumer.java:45、AccessAuditLogConsumer.java:44 | 一致 |
| 导出上限 | 10000、分批 500 | UserOperationLogServiceImpl.java:44-47 | 一致 |
| 死信重放 | 默认 500 / 上限 1000 | DeadLetterLogServiceImpl.java:57-58 | 一致 |
| 哈希链锁/巡检 | 租约 120s、每日 03:10、分段 500 | AuditChainLock.java:44、AuditChainVerifyTask（cron 默认 0 10 3）、AuditLogServiceImpl.java:83 | 一致 |

### 3.4 tech-admin-gateway.md（4/4 一致，另见过滤器计数 §7-1）

| 指标 | 文档值 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| 鉴权白名单 | 6 条 | AuthProperties.java:31-36 | 一致 |
| 鉴权超时 | 连接 3s / 响应 5s | AuthFilter.java:94-95 | 一致 |
| 审计重试补偿 | 队列 10000、每 5s、单条 ≤5 次 | AuditLogSender.java:33-40 | 一致 |
| 限流状态 | 就绪未挂载 | 全仓 rg 无 RequestRateLimiter/RedisRateLimiter 配置或引用 | 一致 |

### 3.5 tech-common.md（4/4 一致）

| 指标 | 文档值 | 代码证据 | 结果 |
| --- | --- | --- | --- |
| 分页双层钳制 | 200（DTO）/500（SQL）、MAX_PAGE_NUM=100000 | BasePageQuery.java:47、PageBounds.java:19-22 | 一致 |
| 密码强度 | ≥8 位含四类字符 | PasswordValidator.java PASSWORD_REGEX | 一致 |
| 类规模 | main 39 / test 10 / util 17 | 目录实数 39/10/17 | 一致 |
| @OperationLog 覆盖 | 18 个使用类 | rg -l 全仓实数 18（13+1+4） | 一致 |

无编造数值：抽查 20 个数值全部可回溯到代码常量/配置默认值/DDL；技术文档已统一声明「设计指标与静态参数，未含压测实测数据」。

## 4. 引用闭环核对结果表（REQ→US/AC 逐条 14 条）

对照 product-scheme.md §5 AC 索引表逐条核对 requirements.md §5 全部验收入口：

| REQ | 验收入口（requirements.md） | 索引表归属（product-scheme §5） | 结论 |
| --- | --- | --- | --- |
| REQ-01 | US-01（AC-01-1/4/5） | AC-01-1/4/5 → US-01，REQ-01（AC-01-1 另列 REQ-02） | 一致 |
| REQ-02 | US-01（AC-01-2/3） | AC-01-2/3 → US-01，REQ-02 | 一致 |
| REQ-03 | US-03 / US-04（AC-03-1～3、AC-04-1） | AC-03-* → US-03/REQ-03；AC-04-1 → US-04/REQ-03、REQ-05 | 一致 |
| REQ-04 | US-02 / US-04 / US-08（AC-02-1～3、AC-04-3、AC-08-1～3） | AC-02-*、AC-04-3 归属一致；AC-08-1～3 索引归 REQ-06（US-08） | **不一致**（REQ-04↔REQ-06 归属冲突，见 §7-2） |
| REQ-05 | US-04 / US-05 / US-10（AC-04-1/2、AC-05-1～3、AC-10-1/2） | 逐条归属一致（AC-05-1 另列 REQ-03、AC-05-3 另列 REQ-08） | 一致 |
| REQ-06 | US-07 / US-08（AC-07-1～3、AC-08-1～3） | AC-07-*、AC-08-* → REQ-06 | 一致 |
| REQ-07 | US-09（AC-09-1～3） | AC-09-* → US-09/REQ-07 | 一致 |
| REQ-08 | US-06（AC-06-1/2） | AC-06-* → US-06/REQ-08 | 一致 |
| REQ-09 | US-14（AC-14-1～3） | AC-14-* → US-14/REQ-09 | 一致 |
| REQ-10 | US-15（AC-15-1～3） | AC-15-* → US-15/REQ-10 | 一致 |
| REQ-11 | US-16（AC-16-1～3） | AC-16-* → US-16/REQ-11 | 一致 |
| REQ-12 | US-11 / US-12 / US-13（AC-11/12/13 各 1～3） | 逐条归属一致（AC-11-3 另列 REQ-13） | 一致 |
| REQ-13 | US-17（AC-17-1～3） | AC-17-* → US-17/REQ-13 | 一致 |
| REQ-14 | US-18（AC-18-1～3） | AC-18-* → US-18/REQ-14 | 一致 |

小结：13/14 一致；1 条归属冲突（REQ-04 vs REQ-06 对 AC-08-*），不影响其余编号存在性与映射方向。

## 5. AC 数值抽查（对照 acceptance.md 已验证事实，8 条全一致）

| AC / 条款 | 数值 | acceptance.md 对应项 | 复核证据 | 结果 |
| --- | --- | --- | --- | --- |
| AC-11-2 导出上限 | 10000 | §2.3 #8 | EXPORT_MAX_ROWS=10000（UserOperationLogServiceImpl.java:44） | 一致 |
| AC-01-2 锁定 | 5 次 / 30 分钟 | §2.1 #13 | MAX_LOGIN_FAIL_COUNT=5、LOCK_DURATION_MINUTES=30 | 一致 |
| AC-01-3 IP 限速 | 20 次 / 15 分钟（含不存在用户） | §2.1 #14 | MAX_LOGIN_FAIL_PER_IP=20、IP_FAIL_WINDOW_MINUTES=15 | 一致 |
| AC-13-1 重放 | 默认 500 / 上限 1000 | §2.3 #11 | REPLAY_DEFAULT_LIMIT=500、REPLAY_MAX_LIMIT=1000 | 一致 |
| AC-03-3 密码防撞 | 最近 5 条 | §2.1 #15 | PASSWORD_HISTORY_SIZE=5 | 一致 |
| §3.8 审计留存 | 200 天 | §2.3 #9 | log.retention-days 默认 200 | 一致 |
| AC-18-1 分页钳制 | 上限内截断 | §2.5 #4 | BasePageQuery 200 / PageBounds 500 | 一致 |
| §3.1 TOTP 防爆破 | 5 次 / 30min 窗口锁 15min | 未单列（盘点口径） | TotpService.java:55（MAX_VERIFY_ATTEMPTS=5）+ 类注释 | 一致 |

## 6. 结构完整性核查表

| 文档 | 章节齐全 | 变更记录 | 事实源 | 结果 |
| --- | --- | --- | --- | --- |
| requirements.md | §1～§10 齐全 | §10 v1.0 | §9（7 类来源） | 通过 |
| product-scheme.md | §1～§9 齐全 | §8 v1.0 | §9（8 类来源） | 通过 |
| tech-admin-api.md | §1～§9 | 无变更记录章节 | §9 | 通过（NOTE：见 §7-5） |
| tech-admin-auth.md | §1～§8 | 无变更记录章节 | §8 | 通过（NOTE：见 §7-5） |
| tech-admin-log.md | §1～§8 | 无变更记录章节 | §8 | 通过（NOTE：见 §7-5） |
| tech-admin-gateway.md | §1～§9 | 无变更记录章节 | §9 | 通过（NOTE：见 §7-5） |
| tech-common.md | §1～§7 | 无变更记录章节 | §7 | 通过（NOTE：见 §7-5） |

## 7. 不一致清单

| # | 文档 | 位置 | 问题 | 定论依据 | 严重度 |
| --- | --- | --- | --- | --- | --- |
| 1 | tech-admin-gateway.md | §3 标题、§7 指标行 | 「9 个 GlobalFilter」与代码不符：全仓 implements GlobalFilter 实数 8 个（§3 表格自身也只列 8 个过滤器，标题与指标行计数错；inventory 同段落无此计数错误） | rg -l 全仓 8 处实现 | P2（计数错误，过滤器清单与 order 本身正确） |
| 2 | requirements.md ↔ product-scheme.md | REQ-04 验收入口 ↔ §5 索引表 | REQ-04 引用 AC-08-1～3，索引表将 AC-08-* 归属 REQ-06（US-08），REQ-06 亦引用同一组 AC | 两文档对照 | P2（引用闭环 1 处归属冲突；AC 编号本身存在） |
| 3 | tech-admin-log.md | §6 指标「表规模」 | 写「sys_user_log 库 5 张表（流水 3 + 哈希链 1 + 死信 1）」，DDL 实际 6 张 CREATE TABLE（含 sys_scheduler_job_slot）；盘点口径为「5 张业务表 + 1 张调度槽表」 | ops/mysql/init/03-log-schema.sql 实数 | P3（口径未对齐，建议标注 5+1） |
| 4 | tech-admin-gateway.md、tech-admin-log.md | §2 路由表末行 / §4.5 标题、§4.7 段落 | 编辑残留重复段在本次修订后仍存在：路由表 terminal-monitoring 行×2、CORS 段×2、log §4.7 调度槽段×2（ADV-39 不一致清单 #2/#3 已登记，未随本次修订清理） | rg -c 计数 | P3（内容正确，建议清理） |
| 5 | 5 份技术文档 | 全文 | 均无「变更记录」章节，ADV-41 新增「技术指标」章节未在文内留修订痕迹；requirements/product-scheme 有变更记录 | 全文检索 | P3（结构完整性部分满足；修订类文档建议补变更记录或在文头注明修订版次） |

未发现技术指标编造数值、US/AC 断号（AC-01-1～AC-18-3 连续 54 条与索引表行数一致）、三分法实质越界（技术选型/指标泄漏）类问题。
