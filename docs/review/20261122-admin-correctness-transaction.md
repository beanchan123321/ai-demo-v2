# admin-api + admin-log 正确性与事务审查报告（子审 A1）

- 任务: LOCAL-20261122-REVIEW-V1ITERATION 子审 A1 (tx_review_admin)
- 日期: 2026-11-22
- 审查范围: api/admin-api 事务边界、api/admin-log MQ/死信/审计哈希链
- 规范依据: SPEC-TRANSACTIONS-01~08、SPEC-EXCEPTIONS-AND-LOGGING-01~08
- 证据目录: .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-admin/tx/

## 结论摘要

扫描 12 个 @Transactional 锚点与 6 个 MQ consumer、1 个审计哈希链服务、1 个死信重放权限守卫。核心结论：

1. admin-api 发现 6 处事务正确性问题（1 处 P1、5 处 P2）、3 处并发正确性问题（P2/P3）；
2. admin-log 发现 6 处 MQ/审计链问题（2 处 P2、4 处 P3）；
3. 审计哈希链写入全局串行机制覆盖完整（唯一写入路径 AuditLogServiceImpl.doSaveBatch，无绕行）；
4. AuditChainLock + TransactionTemplate 组合语义正确（锁→事务→提交→释放顺序无误、锁内无自调用失效）；
5. 死信重放权限校验 fail-closed 语义正确，但白名单 X-Operator-Name 头未参与签名校验，存在深度防御缺口。

## 发现清单

### A1-01 P1 既有债务 — SPEC-TRANSACTIONS-02 违反：register 同类自调用绕过事务代理

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysUserServiceImpl.java:144 → :562
- 触发: register() 调用 this.save(user, roleIds)，同类自调用绕过 Spring AOP 代理，save() 上的 @Transactional 注解完全失效。sys_user 插入 + syncUserRoles 多步写入（含 sys_user_role、sys_user_role_group）在无事务状态下执行
- 影响: 中途异常（如角色关联插入撞唯一键）时用户主体已插入但角色/角色组关联缺失，产生脏数据；与 save() 独立被调用（直接走代理）行为不一致。SysUserController.register(:324) 经此入口进来的注册操作全部受影响
- 分类: 既有债务（v1 迁移遗留代码模式，本次 diff 未改动该行）
- 建议: register() 上移 @Transactional，或改为注入 SysUserService 自代理调用 save()

### A1-02 P2 既有债务 — completeGuide 同类自调用事务失效

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysUserServiceImpl.java:856 → :590
- 触发: completeGuide() 调用 this.updateById(user, null) 绕过 @Transactional 代理
- 影响: 单步写影响有限，但 updateById 内含 redisTemplate.delete(PERMISSION_CACHE_PREFIX) 权限快照删除，事务不生效导致 DB 更新失败时 Redis 快照已删除不可恢复（影响叠加 A1-04/A1-06）
- 分类: 既有债务
- 建议: 与 A1-01 一并处理同类自调用问题

### A1-03 P2 既有债务 — 密码历史吞异常，弱化 SPEC-TRANSACTIONS-03/08

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysUserServiceImpl.java:181 + :207-219 + :272
- 触发: changePassword 调用 recordPasswordHistory，内部 try-catch 吞掉异常仅记日志；且 changePassword 无 @Transactional。resetPasswordWithGenerated 同样无事务，先 resetPassword 后 recordPasswordHistory，中途异常时历史缺失
- 影响: 等保要求密码不可复用（最近 N 次），历史记录失败时该约束被静默绕过——用户改回旧密码不会被拦截。审计上无失败原因落库（违反 SPEC-TRANSACTIONS-08）
- 分类: 既有债务
- 建议: recordPasswordHistory 失败应抛出异常让主流程感知，或至少落库失败原因；resetPasswordWithGenerated 补 @Transactional

### A1-04 P2 既有债务 — 用户/角色/角色组变更事务内混用 Redis 副作用

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysUserServiceImpl.java:597 + :725 + :841
- 触发: updateById/removeById/syncUserRoles 在 @Transactional 事务内调用 redisTemplate.delete(PERMISSION_CACHE_PREFIX) 或 tokenService.refreshPermissionCache
- 影响: MySQL 提交失败（异常回滚）时 Redis 已被清空，用户被强制重新登录重建快照；刷新快照后 DB 又回滚时，快照内容与 DB 状态短暂不一致（SecurityContext 脏数据窗口）
- 分类: 既有债务
- 建议: 用 TransactionSynchronization.afterCommit 或拆分事务边界后再做 Redis 操作

### A1-05 P2 既有债务 — 角色互斥矩阵检查-写入窗口无锁

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleServiceImpl.java:339-390 + api/admin-api/src/main/java/com/aidemo/api/admin/controller/SysUserController.java:540-570
- 触发: SysRoleServiceImpl.assignUsers 和 SysUserController.updateById 都做角色互斥校验（checkRoleMutexForUserAssignment / checkRoleMutexForTargetSet），两者无共享锁/版本约束。两个入口并发分别授予 SYS_ADMIN 与 DATA_AUDITOR 给同一用户时可同时通过校验
- 影响: SEC-011 三权分立矩阵被并发击穿，产生角色互斥违规的持久化数据
- 分类: 既有债务
- 建议: 对目标 userId 加 Redis 互斥锁或引入 sys_user_role 乐观版本号，校验与写入原子化

### A1-06 P2 既有债务 — assignMenus @CacheEvict 提交前清缓存

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleServiceImpl.java:139
- 触发: @CacheEvict(value="menuTree", allEntries=true) 在方法返回后（事务提交前）由 Spring Cache 抽象触发清空。事务提交失败回滚时缓存已被清空，且并发请求可能用旧数据重建缓存造成脏数据
- 影响: menuTree 缓存与 DB 短暂不一致，影响前端菜单树展示
- 分类: 既有债务
- 建议: 改用 afterCommit 钩子或手动在事务提交后清缓存

### A1-07 P2 既有债务 — 部门树 parentId 无环路防护

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysDepartmentServiceImpl.java:128-142 + :88
- 触发: updateById 不校验 parentId 合法性，允许将 parentId 设为自身或形成 A→B→A 环。buildTree 递归无 visited 集合，读取接口触发 StackOverflowError
- 影响: 部门树接口 500，且可能被构造为 DoS 向量
- 分类: 既有债务
- 建议: updateById 增加 parentId != id 且无环校验；buildTree 增加 visited 集合或最大深度限制

### A1-08 P2 既有债务 — 角色组删除先清 Redis 后删 DB

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleGroupServiceImpl.java:189-196
- 触发: removeByIds 先 evictUserPermissions(groupIds)（删 Redis 权限快照），再执行 sysRoleGroupMapper.deleteByIds。DB 删除失败回滚时 Redis 已清空
- 影响: 用户权限快照被误清，需重新登录/重建；与 A1-04 同类时序问题
- 分类: 既有债务
- 建议: 移到事务提交后（afterCommit）执行

### A1-09 P3 既有债务 — refreshUserPermissionCache 事务内逐用户 Redis 串行调用

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleServiceImpl.java:565-578
- 触发: refreshUserPermissionCache 在事务内逐用户调用 tokenService.refreshPermissionCache（含 Redis 读写+权限查询），大规模用户角色调整时 N 次串行调用拉长事务锁持有时间
- 影响: 事务持续时间不可控，并发时可能触发锁等待超时
- 分类: 既有债务
- 建议: 改为收集 userIds 后事务提交后批量异步刷新

### A1-10 P3 既有债务 — evictUserPermissions 逐 key 串行删除

- 位置: api/admin-api/src/main/java/com/aidemo/api/admin/service/impl/SysRoleGroupServiceImpl.java:189-196
- 触发: 同上，逐 userId 循环 redisTemplate.delete，大角色组时 N 次 RTT
- 影响: 事务拉长
- 分类: 既有债务
- 建议: 使用 Redis pipeline/批量 delete

### A1-11 P2 既有债务 — 审计链批量写失败后重放可产生重复审计记录

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/consumer/UserOperationLogConsumer.java:186-215
- 触发: saveAuditChainBatch 失败时把 rawMsgs[i] 落死信表；DeadLetterLogServiceImpl.replayPending 重投回原主题后 saveAuditChainBatch 再次执行。admin_audit_log 无业务唯一键，重放的同一 messageId 会再次进哈希链
- 影响: 审计链记录重复（链本身不断，但 verifyChain 语义上"同一操作出现两次"），等保审计时间线不唯一
- 分类: 既有债务
- 建议: 在 saveBatch 前按 messageId（或消费幂等键）查重，或 admin_audit_log 加 message_id 唯一约束

### A1-12 P2 既有债务 — 死信重放白名单信任链依赖网关剥离，Name 头未参与签名校验

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/support/DeadLetterReplayPermissionGuard.java:71-84 + common/src/main/java/com/aidemo/common/util/ServletRequestUtil.java:114-142 + gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/AuthFilter.java:131-142
- 触发: requireReplayAllowed 优先按 operatorName 白名单（默认 admin）放行。X-Operator-Name 头本身未纳入 X-User-Sig 签名材料（签名仅覆盖 userId:ts），identityHeaderGuardFilter 也只按 Id 头验签。Name 头完整性依赖网关 stripForgedIdentityHeaders 全量剥离+服务间 InternalAuthToken 共享令牌
- 影响: 若未来新增绕过网关的入口（如内部服务间调用直接携带 Name 头），白名单可被伪造；当前网关剥离机制下为深度防御缺口而非直接可利用漏洞
- 分类: 既有债务
- 建议: 签名材料纳入 username，或白名单改用 operatorId 精确匹配（一致性更高）

### A1-13 P3 既有债务 — MQ 消费幂等键依赖生产端 messageId 唯一性

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/consumer/UserOperationLogConsumer.java:120-141 + common/src/main/java/com/aidemo/common/aspect/OperationLogAspect.java:207/256
- 触发: 消费端批内 Set<String> seenMessageIds 去重 + DB message_id 唯一键 + ON DUPLICATE KEY UPDATE 幂等，设计正确。但生产端每次 asyncSend 生成新 UUID，若生产端重试时重新构造消息（而非复用原 body），messageId 变化导致去重失效
- 影响: 理论上生产端重试路径可能产生重复流水（OperationLogAspect 用 asyncSend，失败无内置重发逻辑，当前实现下风险较低）
- 分类: 既有债务
- 建议: 生产端 messageId 生成一次后持久到切面上下文/TraceContext，重试复用

### A1-14 P3 既有债务 — AuditChainLock 120s TTL 覆盖事务不可控时长

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/support/AuditChainLock.java:44-75 + api/admin-log/src/main/java/com/aidemo/api/log/service/impl/AuditLogServiceImpl.java:102-116
- 触发: 锁 120s TTL 覆盖最坏批次估算，但 DB 卡顿（连接池耗尽/慢查询）可能超过 120s；超时后另一副本 acquire 成功进入写链，同时原持有者事务仍在进行中→并发分叉
- 影响: 现网 admin-log 单实例部署时由 JVM synchronized(chainLock) 缓解；多副本部署为理论风险
- 分类: 既有债务
- 建议: 引入锁续期（看门狗）或将批次大小与 TTL 动态对齐

### A1-15 P3 既有债务 — 死信去重键 DB 失败后 Redis 键已占用

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/service/impl/DeadLetterLogServiceImpl.java:93-113
- 触发: tryMarkDedupKey 成功后 logDeadLetterMapper.insert 抛异常，重试到达时 SETNX 返回 false 直接跳过
- 影响: 死信记录丢失（重试不再落库），除非人工清理 Redis 键或 7 天 TTL 过期
- 分类: 既有债务
- 建议: DB 插入失败时删除已标记的 Redis 去重键（补偿性 del），或记录失败日志后人工告警

### A1-16 P3 既有债务 — AuditLogServiceImpl.saveBatch 事务边界正确（核实通过）

- 位置: api/admin-log/src/main/java/com/aidemo/api/log/service/impl/AuditLogServiceImpl.java:102-116
- 触发: 任务要求验证"TransactionTemplate 包锁，锁获取→事务→提交→释放"顺序与锁内自调用失效
- 核实结果: 顺序正确——acquireChainLock（锁）→ transactionTemplate.executeWithoutResult（事务）→ finally release（释放）。TransactionTemplate 编程式事务无代理失效问题；JVM synchronized(chainLock) 与 Redis 锁双层保护。RELEASE_SCRIPT compare-and-delete 语义正确，仅持有者本人可释放
- 分类: 核实通过（无缺陷）

### A1-17 核实通过 — 审计链写入全局串行覆盖完整

- 位置: 全仓 rg "AdminAuditLogMapper" --type java 输出（证据 scan-auditchain-coverage.json）
- 核实结果: 生产代码仅 AuditLogServiceImpl.doSaveBatch 调用 adminAuditLogMapper.insert，全部写入收敛到 AuditLogService.saveBatch/save；无 Controller/Consumer/Task 绕行直写
- 分类: 核实通过（无缺陷）

### A1-18 核实通过 — config/message 事务边界顺带核查

- 位置: SysConfigServiceImpl.java:63 / SysMessageServiceImpl.java:46-86
- 核实结果: 事务边界合理，无自调用失效，rollbackFor=Exception.class，无长耗时外部调用（SPEC-TRANSACTIONS-04 通过）
- 分类: 核实通过（无缺陷）

## 门禁与 Sonar 状态

- 本子任务未触发 Maven/Sonar/ESLint 扫描（子审 A1 仅静态审查，主审任务统一跑门禁）；
- 审计链 mapper 直写覆盖核查使用 rg 完成（证据 scan-auditchain-coverage.json）；
- Sonar 上传与 Quality Gate 等待由主审任务负责，本报告不重复声明。

## 未覆盖项与残留

1. gateway/admin-gateway 自身的 RocketMQ 发送幂等（AuditLogSender）仅覆盖到 messageId 传递，未深入网关重试队列持久化实现；
2. admin-log 三张日志表的 DDL 唯一约束实际索引存在性未直接连库核实（以 mapper XML 与迁移脚本为准）；
3. 并发冲突的实测复现（A1-05）未做集成测试，仅有静态推演证据；
4. 本报告只覆盖静态正确性/事务维度，不替代 AI Test 行为验证与 Acceptance 独立验收。

## 统计

| 级别 | 计数 |
|---|---|
| P0 | 0 |
| P1 | 1 |
| P2 | 11 |
| P3 | 7（含 3 条核实通过记录） |

分类: 全部为既有债务（本次 diff 未改动上述任何行）；误报 0 条；核实通过 3 条。
