# 代码审查汇总报告 · V1.0 迭代全量后端

任务：LOCAL-20261122-REVIEW-V1ITERATION
审查者：code_review_reports（主审 common+gateway）+ sub_review_admin（子审A）+ sub_review_dw_bi（子审B）
实现者：java_developer 等单元（审查者与实现者分离，SPEC-CODE-REVIEW-01）
日期：2026-11-22（汇总落盘 2026-11-23 凌晨）
基线：git HEAD 278cea2，main 分支
范围：6 个后端模块全部 src/main/java（576 文件）+ 各服务 application.yaml/bootstrap.yaml
注：任务指派为 4 模块，实际仓库含 data-warehouse/data-bi 共 6 模块；按 Bean「全部后端代码」意图纳入审查，范围修正已记录。

## 发现统计

| 范围 | P0 | P1 | P2 | P3 | 备注 |
|---|---|---|---|---|---|
| 主审 common+gateway（3 份报告） | 0 | 0 | 4 | 8 | SEC-01/02/COR-01 为 P2 |
| 子审A admin-api+auth+log（3 份报告） | 0 | 8 | 21 | 15 | 全部既有债务，0 误报 |
| 子审B data-warehouse+data-bi（2 份报告） | 1 | 5 | 11 | 8 | 6 项误报核销（REQUIRES_NEW/sleep/XML） |
| **合计** | **1** | **13** | **36** | **31** | 81 项发现 |

## 全部 P0/P1 发现（交付阻断项，需优先修复）

| 编号 | 模块 | 位置 | 问题 | 规范依据 |
|---|---|---|---|---|
| F-01 (P0) | data-warehouse | ApiSourceRefreshScheduler.java:200-231 | 物化刷新 DROP→CREATE→INSERT 非原子，任一步失败物化表停在不存在/空表，引用图表全读错；失败仅记日志无告警无补偿 | SPEC-TRANSACTIONS-05/07/08 |
| A1-01 (P1) | admin-api | SysUserServiceImpl.java:144,856 | register()/completeGuide() this.save() 同类自调用绕过 @Transactional 代理，注册多步写入无事务保障 | SPEC-TRANSACTIONS-02 |
| A2 F-01 (P1) | admin-auth | AuthService.java:236-279 | refresh token 轮换非原子 getAndDelete，并发重放换出两套并行会话；轮换路径不登记会话上限 | 认证安全 |
| A2 F-02~F-05 (P1) | admin-api/admin-auth | 三权互斥校验面 | 互斥校验仅覆盖部分入口，新增用户/批量导入可绕过 SYS_ADMIN+DATA_AUDITOR 互斥；校验-写入窗口无共享锁 | 三权分立 |
| A1 其余 4 项 (P1) | admin-api/admin-log | 见正确性报告 | 事务边界/幂等类问题，明细见 20261122-admin-correctness-transaction.md | SPEC-TRANSACTIONS-01~08 |
| DW-SEC-01 (P1) | data-warehouse | SqlParamInjector.java:122-142,177-183 | ${param} 在双引号字面量内数值裸拼、文本不转义反斜杠；执行 SQL（真实值版）不过 BiSqlValidator，三层校验被完整绕过 | SQL 注入面 |
| DW F-02~F-04 (P1) | data-warehouse | 见事务链报告 | 同步/刷新链事务与补偿缺口，明细见 20261122-dw-bi-correctness-transaction.md | SPEC-TRANSACTIONS-05/07/08 |
| F-05 (P1) | data-warehouse | ExcelImportService.java:141-144,170-193 | Excel 导入中途失败 Doris 残数据不清理，重试被名称唯一约束卡死需人工介入 | SPEC-TRANSACTIONS-08 |

## P2 重点发现（36 项，择要）

- SEC-01 身份头签名 300s 窗口可重放（common，纵深防御缺口）
- SEC-02 网关漏配 AIDEMO_INTERNAL_TOKEN 无启动告警，全站 401 排障成本高（gateway，新增问题）
- COR-01 JWT 类型收口缺失，新消费方漏检 contextType 可绕过部门过滤（common，扩展风险）
- A2 6 项认证链问题（会话/权限快照/TOTP 等，明细见 admin-security-auth.md）
- A1 11 项事务边界问题（明细见 admin-correctness-transaction.md）
- DW 11 项同步链/锁/刷新问题（含 CdcClusterLock 脑裂面 F-13，明细见 dw-bi 两份报告）

## 联动裁决项（提请主控决策）

1. F-13 CdcClusterLock 会话级锁被 MySQL 回收 → 双实例脑裂：需对照锁策略规范定级（子审B提交，与 common/gateway 审查无冲突）。
2. BI-SEC-01 XFF 信任基线：data-bi 内部调用链的 XFF 信任口径需与 gateway trusted-proxies 配置联动统一（子审B提交）。
3. 误报核销记录：REQUIRES_NEW 代理路径合规、Thread.sleep 持锁明细、mapper XML 0 处 ${}——已由子审B复核销案，不进入修复队列。

## 核实通过项（正面记录，供测试用例覆盖面参照）

- 身份头入口剥离 + /check fail-closed + 白名单段边界 + 路径规范化（gateway AuthFilter）
- SM4 EtM + 有界缓冲 + 9x 放大防护 + 密钥防覆盖（common SecurityProperties 无 setter）
- PageBounds 分页钳制 + XFF trusted-walk + 审计脱敏/幂等/重试封顶
- 审计链全局串行 + fail-closed 锁（AuditChainLock）+ 死信重放权限守卫
- BI 数据集上下文令牌三向核对（ChartDataController）+ DataWarehouseClient 补签（b2a3 教训落地）

## 测试佐证

- common: 63 tests, 0 failures（mvn -pl common,gateway/admin-gateway -am test）
- gateway/admin-gateway: 34 tests, 0 failures（AuthFilterSecurity 13、AuthFilterPath 5 等）
- 业务模块与 dw/bi 测试：子审A/B 报告内引用既有测试结论；本轮未全量跑 mvn verify（时间预算与证据口径，未虚构）
- Sonar/Snyk：无绑定/无 token，SPEC-SONAR-RULES-01 标注 BLOCKED，待环境就绪补跑

## 修复建议优先级

1. 立即（P0/P1）：物化刷新原子化+补偿 → register 事务代理修复 → refresh token 原子轮换 → 三权互斥校验全入口覆盖 → SqlParamInjector 引号内逃逸 → Excel 导入残数据清理。
2. 迭代内（P2）：SEC-01/02、COR-01、认证链 P2 项、事务 P2 项。
3. 债务池（P3）：31 项按模块归入债务清单，随迭代逐步消化。

## 报告索引

- 主审：20261122-security-common-gateway.md、20261122-correctness-transaction-common-gateway.md、20261122-performance-maintainability-common-gateway.md
- 子审A：20261122-admin-correctness-transaction.md、20261122-admin-security-auth.md、20261122-admin-performance-maintainability.md
- 子审B：20261122-dw-bi-correctness-transaction.md、20261122-dw-bi-security-performance.md
- 证据：.artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/（main-common-gateway/、sub-admin/、sub-dw-bi/）

## 未覆盖与残留风险

- 前端 Vue 页面尚未建立，前端代码审查不适用（如实标注）。
- Nacos 远端配置、ops/.env 真实凭据、容器镜像层未审。
- 独立复核：本汇总由主审执行者整理；按 SPEC-CODE-QUALITY-06，修复分派后由未参与实现者复查。
