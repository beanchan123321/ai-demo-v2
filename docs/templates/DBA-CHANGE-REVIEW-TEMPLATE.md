# DBA 数据库变更与 SQL 审查单

> **模板适用**：表结构变更（DDL）、索引调整、大表数据清理、慢 SQL 治理（对齐已生效 SPEC-DBA-OPERATIONS；数据建模设计侧见 SPEC-DATABASE-DESIGN）。

## 1. 变更基本信息

| 字段 | 内容 |
|---|---|
| 变更标题 | |
| 发起人 / 归属服务 | |
| 目标库 / 目标表 | <目标库> / <目标表>（示例占位，不写实例名） |
| 变更分级 | [ ] L1 轻量（低峰直接执行） / [ ] L2 中型（低峰显式在线算法且不锁表） / [ ] L3 高危（大表或改列类型，先演练或使用在线变更工具；SPEC-DBA-OPERATIONS-07） |
| 是否涉及共库 | [ ] 否 / [ ] 是（说明受影响模块与列宽核查结果）： |
| 计划执行窗口 | |

## 2. 变更 SQL 与回滚 SQL（SPEC-DBA-OPERATIONS-07/09）

- 正向脚本路径：<迁移脚本目录>/YYYYMMDD-xxx.sql（开头含 SET NAMES utf8mb4）
- 全新安装同步：[ ] 已同步初始化脚本 / [ ] 不适用
- 回滚脚本路径：
- 在 <演练环境> 演练结论（耗时 / 锁算法 INSTANT/INPLACE / 冒烟结果）：

## 3. 物理建模与执行计划审查（SPEC-DBA-OPERATIONS-01~06）

- [ ] 引擎 InnoDB、字符集 utf8mb4、同库不混用排序规则，显式主键与注释（SPEC-DBA-OPERATIONS-01）
- [ ] 主键为无符号长整型趋势递增 ID，长整型主键配套字符串序列化（SPEC-DBA-OPERATIONS-02）
- [ ] 时间 DATETIME、金额 DECIMAL；无 SELECT *、分页无大字段；复杂查询上线前执行计划准入，无全表扫描与无界索引扫描（SPEC-DBA-OPERATIONS-03/05/06）
- [ ] 联合索引符合最左前缀，单表二级索引 ≤5 个（SPEC-DBA-OPERATIONS-04）
- [ ] 已附核心 SQL 的 EXPLAIN 输出（确认无 ALL 全表扫描与高频 Using filesort）：

（粘贴 EXPLAIN / EXPLAIN ANALYZE 关键行）

## 4. 风险、MDL 防护与审批

- [ ] 执行前检查 innodb_trx 无 >10s 长事务，DDL 会话设置锁等待超时（SPEC-DBA-OPERATIONS-07）
- [ ] 涉及删除/清理数据前已留存备份并可时间点恢复（每日全量 + 日志留存 ≥7 天；SPEC-DBA-OPERATIONS-09）
- 审查人（DBA / 架构师）：________ 日期：________ 结论：[ ] 通过 / [ ] 退回修改

