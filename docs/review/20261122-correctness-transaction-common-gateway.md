# 代码审查报告 · 正确性与事务维度（common + gateway 主审）

任务：LOCAL-20261122-REVIEW-V1ITERATION
审查者：code_review_reports（主审）/ 实现者：java_developer 等单元（审查者与实现者分离）
日期：2026-11-22
规范依据：SPEC-CODE-QUALITY-01/02、SPEC-CODE-REVIEW-02/03、SPEC-TRANSACTIONS-01~08（common/gateway 无 DB 事务面，重点核对外部副作用与异常路径）
范围：common/src/main/java + gateway/admin-gateway/src/main/java
基线：git HEAD 278cea2，main 分支

## 结论摘要

common/gateway 无数据库事务面（gateway 排除 DataSource 自动配置、common 无 Repository），事务红线不直接适用。正确性维度发现 2 项 P2、3 项 P3；异常路径与审计链路设计良好（BusinessException 与系统异常分流、审计消息幂等 ID、审计重试有界队列 + 毒消息封顶 + 停机清刷 deadline）。

## 发现清单

### COR-01 数据集上下文令牌与登录令牌同密钥同校验入口，type 区分仅靠业务层 claim 检查（P2 · 既有债务）

- 位置：common/src/main/java/com/aidemo/common/util/JwtService.java:86-108（generateDatasetContextToken）、124-132（getUserId 无 type 区分）；api/data-warehouse/src/main/java/com/aidemo/api/warehouse/controller/ChartDataController.java:61-94（validateDatasetContext）
- 触发条件：登录 token（无 contextType claim）被直接当作数据集上下文令牌提交时，仅靠 ChartDataController.validateDatasetContext 的业务层校验区分；其他未来消费方若只调 getUserId/validateToken 而不检查 contextType，会把登录 token 当上下文令牌用。
- 现状分析：当前唯一消费方 ChartDataController 已完整校验（contextType + userId/deptId/deptIds 三向核对 + 与请求头一致性），当前无实际可利用面；但 JwtService 层未做 type 收口（如 validateToken(claims, expectedType)），类型安全依赖每个消费方自律。
- 影响：扩展风险，非当前漏洞。新增消费方漏检 contextType 时，普通 token 可绕过部门过滤（行级权限 CURRENT_USER_* 注入依赖 deptId）。
- 分类：既有债务。建议 JwtService 增加 claim 校验收口或至少在 generateDatasetContextToken 的 javadoc 标注消费方义务清单。

### COR-02 JwtService.getUserId 的 Integer/Long 分支处理（P3 · 边界核实）

- 位置：common/src/main/java/com/aidemo/common/util/JwtService.java:125-132
- 触发条件：JSON 反序列化数值超出 int 范围时 Jackson 解析为 Long；小数值场景（如 userId < 2^31）按 Integer 解析。
- 现状分析：已做 instanceof Integer 分支，无溢出问题；标注为边界核实通过。
- 分类：核实通过，无需修复。

### COR-03 AuditLogSender.scheduleWithFixedDelay 异常隔离已到位（核实通过）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/AuditLogSender.java:107-121（drainBuffer 全包 try/catch）
- 现状分析：ScheduledExecutorService 任务异常会静默取消后续调度，此处已整体包 try/catch，注释明确说明；停机 flushOnShutdown 带 15s deadline 防挂死。
- 分类：核实通过。

### COR-04 GlobalExceptionHandler 全局异常与业务异常分流清晰（核实通过）

- 位置：common/src/main/java/com/aidemo/common/handler/GlobalExceptionHandler.java:59-116
- 现状分析：BusinessException/校验异常/路由 404/唯一键冲突/上传超限分别 WARN 不推异常管道，兜底 Exception ERROR + 推 operation-exception-log；e.getMessage() 不回显前端（渗透整改注释在位）。
- 分类：核实通过。

### COR-05 PageBounds 分页钳制完备（核实通过）

- 位置：common/src/main/java/com/aidemo/common/util/PageBounds.java:1-60
- 现状分析：pageNum/pageSize 钳制 + offset 用 long 计算饱和到 int 上限，消除负数 offset 与 int 溢出（等保 B3-3 落实）。调用方是否全量接入由子审 A 在业务模块核对。
- 分类：common 层核实通过；接入完整性待子审确认。

### COR-06 Thread.sleep 中断处理正确（核实通过）

- 位置：api/admin-log/src/main/java/com/aidemo/api/log/support/AuditChainLock.java:91-95
- 现状分析：InterruptedException 后恢复中断位并返回 null（放弃本轮锁获取），无吞中断问题。
- 分类：核实通过。

## 事务与外部副作用核对（SPEC-TRANSACTIONS-05/06）

- gateway 审计发送（AuditLogSender）：MQ 异步 + 有界队列重试 + 毒消息封顶 + 停机清刷，消费端按 messageId 幂等去重（AuthFilter.java:352-353、GlobalLogFilter.java:102-103 注释明确）。无本地事务包裹外部副作用，符合规范。
- common OperationLogAspect：asyncSend 失败时 log.error 保留 payload 供人工恢复（GlobalExceptionHandler.java:224-233 同款）。审计丢失可追（日志保留 payload），不破坏数据一致性。
- gateway/ common 均无跨资源事务语义需求；SPEC-TRANSACTIONS-01~04（本地 DB 事务边界）在本范围不适用，业务模块事务面由子审 A/B 核对。

## 未读部分与残留风险

- 业务模块（admin-api/admin-auth/admin-log/data-warehouse/data-bi）的事务与正确性由子审 A/B 独立出具（见 20261122-admin-*.md、20261122-dw-bi-*.md）。
- Sm4Util 加解密对账测试依赖 Sm4UtilMacTest（common/src/test）佐证，本轮未单独跑（测试验证阶段统一执行）。
