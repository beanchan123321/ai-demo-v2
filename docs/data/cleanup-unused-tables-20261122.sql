-- ============================================================================
-- ADV-118 · 无用表清理脚本（仅入库交付，不在此环境执行）
-- ----------------------------------------------------------------------------
-- 统筹单：ADV-116 · 执行单元：data_engineer · 日期：2026-11-22
-- 目标库：admin 平台库（ops/mysql/init/01-schema.sql 对应库）
-- 目标表：monitor_rule（监控域遗留表）
--
-- ⚠ 执行边界（任务约束）：本脚本仅随仓库交付，不在此环境直连任何数据库执行；
--   由 DevOps 单元在目标环境评审后按变更流程执行。
--
-- ----------------------------------------------------------------------------
-- 一、判定依据（引用面证据摘要，2026-11-22 全仓核查）
-- ----------------------------------------------------------------------------
-- 1. v2 全仓检索（rg，含大小写变体 monitor_rule / MonitorRule / MONITOR_RULE）：
--    api/、common/、gateway/、scripts/、quality/、references/、memory/ 的
--    Java / MyBatis XML / resources / YAML / 前端配置零业务引用；全部命中均为
--    文档标注与工具产物：
--      - docs/architecture/data/DICTIONARY.md、docs/data/DATA-DICTIONARY.md（字典标注，本次同步更新）
--      - scripts/gen-dict-md.ps1、docs/data/gen-dict-md.ps1（字典生成脚本硬编码描述）
--      - docs/agents/data-dictionary-governance/*、docs/agents/v1-admin-docs/*（治理提案与 v1 吸收文档的历史记录）
--      - ops/mysql/init/01-schema.sql 第 18-49 行（建表 DDL 本身，交由 DevOps 移除）
-- 2. 种子数据：ops/mysql/init/02-seed-core.sql 不含 monitor_rule 数据行（种子仅
--    覆盖 dept/role/menu/permission/role_menu/role_permission/user/user_role/
--    config/role_group/role_group_role/job_slot 12 类核心数据）。
-- 3. v1 只读参考仓（C:/Users/Administrator/IdeaProjects4/ai-demo，只读未改动）：
--    monitor_rule 为 v1 monitor-service 核心表（api/monitor-service/.../MonitorRuleMapper.xml
--    及多个迁移脚本真实读写，后续还加过 dataset_id/rule_code 列）；v2 未迁移
--    monitor-service 模块，该表域功能缺失，故在 v2 内为纯遗留。
-- 4. 其余 16 张平台表均有活跃 Mapper/代码引用（api/admin-api 各 Sys*Mapper.xml、
--    common SchedulerSlotStore 等），全部保留；日志库 6 表均有 admin-log Mapper
--    引用，保留。
--
-- 判定结论：monitor_rule → 清理（DROP）；无其他「v2 完全无引用」平台表；无「待确认」表。
--
-- ----------------------------------------------------------------------------
-- 二、清理语句
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `monitor_rule`;

-- ----------------------------------------------------------------------------
-- 三、回滚说明
-- ----------------------------------------------------------------------------
-- 回滚方式：从 ops/mysql/init/01-schema.sql 复原，或直接执行下方附录 CREATE 语句
-- （两者等价：附录为 01-schema.sql 第 25-48 行原样拷贝；若 DevOps 已同步移除
-- 01-schema.sql 建表块，则回滚只能走本附录）。
-- 注意：回滚仅重建表结构；本表无种子数据，空库初始化环境无数据损失；如需恢复
-- 历史数据，须从 v1 源库或备份另行导入。
--
-- ----------------------------------------------------------------------------
-- 附录：monitor_rule 建表 DDL（回滚用，源自 ops/mysql/init/01-schema.sql 第 25-48 行）
-- ----------------------------------------------------------------------------
CREATE TABLE `monitor_rule` (
  `id` bigint NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `datasource_id` bigint DEFAULT NULL,
  `datasource_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `dataset_table_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `metric_fields_json` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `cron_expression` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `enabled` tinyint DEFAULT '1',
  `ai_agent_enabled` tinyint DEFAULT '0',
  `agent_id` bigint DEFAULT NULL,
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `last_run_time` datetime DEFAULT NULL,
  `next_run_time` datetime DEFAULT NULL,
  `error_count` int DEFAULT '0',
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_by` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `update_by` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
