# admin-api / admin-log 性能与可维护性审查报告（子审 A3）

| 项 | 内容 |
|---|---|
| 任务 | LOCAL-20261122-REVIEW-V1ITERATION · 子审 A |
| 范围 | api/admin-api（主）、api/admin-log（顺带）；admin-auth 性能面归子审 A2 |
| 方法 | 纯静态审查（rg 扫描 + 关键类通读），规范依据 docs/standards/backend/{transactions,exceptions-and-logging,java-coding}.md 与 ArchitectureTest |
| 证据 | .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/perf/scan-evidence.md |
| 日期 | 2026-11-22 ~ 2026-11-23 · 执行者：/root/code_review_reports/sub_review_admin（perf 子代理因并发槽位满，由主代理自担） |

## 发现统计

| 严重度 | 数量 | 编号 |
|---|---|---|
| P1 | 2 | PM-01、PM-02 |
| P2 | 4 | PM-03、PM-04、PM-05、PM-06 |
| P3 | 3 | PM-07、PM-08、PM-09 |
| P0 | 0 | — |

## PM-01 停机路径 flushOnce 不分批，最坏可拼出 26 万行单条 INSERT

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/consumer/SysMessageBatchWriter.java:218-235（flushOnce），stop 在 :141。
- 触发条件：应用停止时队列中积压大量批次（上限 4096 批 × 每批最多 64 行）。flushOnce 将 drainTo 出的全部 items 拼进一个 batch，一次 insertBatchIgnore 提交。
- 影响：单条 INSERT IGNORE 行数可达数十万级，超过 max_allowed_packet 或超长锁表会导致停机路径写入失败、已 ack 等待的消费线程全部失败（futures.completeExceptionally），交 MQ 重试；停机时 MySQL/网络压力大时必然复现。正常运行路径 flushBatch 有 64 行上限，仅停机路径漏保护。
- 分类：既有债务。
- 建议：flushOnce 内复用 flushBatch 的 64 行上限分批写入。

## PM-02 assignPermissions 在 @Transactional 事务内做 N+1 查询并逐用户刷 Redis

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleServiceImpl.java:266-306（方法），N+1 循环 :285-293，事务内刷新 :305，refreshUserPermissionCache 循环 Redis :552-577。
- 触发条件：给大角色（用户数多）分配权限，或权限点数量大。
- 影响：违反 SPEC-TRANSACTIONS-04（事务内长耗时操作）：DB 连接与行锁持有时间随用户数/权限点数线性放大；Redis 慢或不可达时事务被无限拉长甚至拖垮连接池。同模式还出现在其他写事务的快照刷新处（如 SysRoleGroupServiceImpl 的关联变更）。
- 分类：既有债务（注释显示 N+1 部分已经过 SEC-024 批量化改造，但校验循环与事务内 Redis 刷新未改）。
- 建议：权限点存在性校验改一条 IN 查询；refreshUserPermissionCache 移出事务（TransactionSynchronization afterCommit 或方法级拆分）。

## PM-03 部门名无数据库唯一约束，导入防重仅应用层

- 位置：ops/mysql/init/01-schema.sql:79-101（sys_dept 无 name/dept_code 唯一键）；api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysDepartmentImportServiceImpl.java:141-146（validateRowBasics 仅查内存 Map 与批内 Set）。
- 触发条件：并发导入两个 Excel、或导入与手工建部门并发，同名部门均可插入成功。
- 影响：同名部门并存会破坏「上级部门名称」按名称解析的导入语义与前端展示；与 sys_config/sys_role/sys_user 均有唯一键的基线不一致。属数据完整性防线缺口，依赖应用层检查的窗口始终存在。
- 分类：既有债务。
- 建议：加 UNIQUE(name)（或 name+deleted 组合）并处理存量重名；dept_code 视业务口径决定是否加 UNIQUE。

## PM-04 部门导入无行数上限且解析为 O(n^2)

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysDepartmentImportServiceImpl.java:88-111（importDepts，无 MAX_IMPORT_ROWS 对标），:188-208（insertPendingInRounds，pass <= remaining.size()），:213-219（processPending 内 pending.stream().anyMatch 线性扫）。
- 触发条件：恶意或误传超大 xlsx；importUsers 有 1000 行上限（SysUserImportServiceImpl.java:55,107-108）而部门导入没有，口径不一致。
- 影响：大文件全量读入内存 + 多轮全列表扫描，接口长时间占用内存与 CPU；多轮插入逐行 insert（非批量），高峰期长事务风险。
- 分类：既有债务（用户导入已有防护，部门导入缺失）。
- 建议：对齐 1000 行上限；parentInFile 判断改 Set；校验与插入分阶段批量落库。

## PM-05 SysMessageBatchWriter 停机路径存在 flusher 与 flushOnce 竞态

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/consumer/SysMessageBatchWriter.java:141-156（stop）、:158-176（loop）、:218-235（flushOnce）。
- 触发条件：stop() 中 flusher join(3000) 超时后线程仍存活并继续 poll 队列，而 flushOnce 已 drainTo；同一 BatchItem 的 future 只会被完成一次，但队列元素被两方争抢，出现双写（INSERT IGNORE 幂等兜底）或完成时机错乱。
- 影响：停机日志可能出现写入循环异常或等待超时；因 INSERT IGNORE + 唯一键兜底，不会丢数据或重复业务副作用，实际风险为停机噪音与偶发等待超时。
- 分类：既有债务（低概率路径）。
- 建议：stop 中先置 running=false、flushOnce 完成后再 interrupt/join；或 drainTo 前等待队列静止。

## PM-06 角色组详情接口 N+1 部门查询与全表角色扫描

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleGroupServiceImpl.java:105-121（getDetail 循环）、:281-289（resolveDeptName 逐 deptId 走 sysDepartmentService.getById → selectById）、:271-279（loadRoleMap 用 selectList(null) 全表过滤）。
- 触发条件：角色组挂载角色数多、且各角色所属部门分散时。
- 影响：详情接口 DB 往返次数 = 全表角色 + 去重部门数；管理后台低频调用，量级可控，属可维护性问题（模式已在本仓库其他文件有批量 IN 的先例可循）。
- 分类：既有债务。
- 建议：loadRoleMap 改 selectByIds；resolveDeptName 用一次 selectByIds 批量取。

## PM-07 TotpController 直调 SysUserMapper（已冻结登记的存量分层违规仍未整改）

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/controller/TotpController.java:36（全限定名注入 SysUserMapper）、:60（直调 selectById）。
- 触发条件：ArchitectureTest 红线 3 以 FreezingArchRule 冻结基线方式放行存量，新增违反仍失败。
- 影响：测试注释中已自我记录为「AGENTS §17 未记录的新架构债」；controller 绕过 service 层，权限/缓存/脱敏等横切逻辑无法统一收口。
- 分类：既有债务（已登记，整改后需 -Darchunit.freeze.refreeze=true 重建基线）。

## PM-08 admin-log、admin-auth 无 ArchUnit 架构红线测试

- 位置：api/admin-api/src/test/java/com/aidemo/api/admin/arch/ArchitectureTest.java（@AnalyzeClasses packages="com.aidemo.api.admin"）。
- 触发条件：admin-log/admin-auth 新代码不受红线 3 等规则约束。
- 影响：两模块 controller→mapper、service→controller 等分层回归无自动化防线；admin-log 现有 controller（LogController/DeadLetterController/AuditLogController）静态审查未见直调 mapper，但防线缺失是结构性问题。
- 分类：既有债务。

## PM-09 SysRoleGroupServiceImpl 缓存清理逐键删除

- 位置：api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleGroupServiceImpl.java:262-269（evictUserPermissionCache 按 userId 循环 redisTemplate.delete）。
- 触发条件：角色组关联用户数大时（如大部门全员角色组）。
- 影响：Redis RTT × 用户数，管理操作变慢；与 PM-02 同根因，量级小、影响轻。
- 分类：既有债务。
- 建议：pipeline/mget 批量删除。

## 正面确认（无需整改）

- SysMessageBatchWriter 正常路径微批设计合理（有界队列背压、ack 后才返回、唯一索引幂等兜底重试）。
- LogRetentionTask 分批 2000 + 50 万单次上限 + ClusterJobLock 单节点 + 中途失败返回已删数量（符合 SPEC-EXCEPTIONS-07 不伪装成功）。
- AuditChainVerifyTask 同样有 ClusterJobLock 集群互斥。
- SysUserImportServiceImpl 有 1000 行上限、单行失败跳过不中断、导出路径批量 IN 消除 N+1。
- SysMenuServiceImpl:132-137 菜单祖先补齐为内存回溯，非 N+1。
- Thread.sleep 仅存在于 AuditChainLock.java:92 锁重试退避，属合理用法；全模块无业务同步 sleep。
- controller 层无新增 mapper import（除 PM-07 存量）。

## 未覆盖项

- admin-auth 性能面（登录限流、token 存储读放大）归子审 A2。
- MQ consumer 幂等与死信链路正确性归子审 A1（本报告仅覆盖 admin-log 两个 task/service 的性能面）。
- 未运行 Maven/ArchUnit 实际构建验证（纯静态审查；不改业务代码的任务口径）。
