# Flyway 全模块基线标准落地（ADV-142，2026-11-28）

## 结论

- 架构：全模块自治（每模块自带 db/migration/）+ 独立历史表（flyway_schema_history_<module_snake>）+ 表归属 SSOT（同表唯一模块迁移，严禁跨模块 ALTER）。
- 8 模块对照：admin_api / admin_log / data_bi / data_warehouse / monitor / kb / ai_gw 接入；**admin-auth 无库豁免**（pom 显式排除 mybatis-spring-boot-starter 与 spring-boot-starter-jdbc + yaml 排除 DataSourceAutoConfiguration，无 jdbc:mysql 连接）。
- baseline-version 统一为 1（baseline-existing-schema）：存量表记为 V1，首个增量从 V2 起；kb/gw 此前 baseline-version: 0 会把非空库全部当基线导致 V1 被跳过，已统一为 1。
- 测试兜底：有 application-test.yml 的模块（admin-auth/admin-log）显式 spring.flyway.enabled=false。

## 关键坑

1. **根 POM version-less 条目反而炸版本**：root pom dependencyManagement 里给 spring-boot-starter-flyway/flyway-mysql 写无版本条目，会整体覆盖 parent（spring-boot-starter-parent 4.2.0）的带版本声明，全链路 version missing。正确做法：parent BOM 已管的坐标只在根 POM 写注释说明（Flyway 解析为 12.11.0），子模块写坐标不带版本即可。
2. **多写者并行竞态**：data_engineer 与主控同时轮换 catalog.json / ADV-12-approved.json 发生过覆盖回退；data_engineer 用幂等脚本原子重放收敛，AGENTS.md 哈希链由用户提交 1b0c861 闭合。教训：批准记录与 catalog 的哈希轮换同一批次内应指定唯一执行者。
3. **豁免判定要落地为规范条文**：STANDARD.md 6.1 对照表保留 admin-auth 行并标注「豁免（无库纯鉴权服务，无数据源）」，防止未来误接。

## 规范与规则锚点

- docs/standards/database/STANDARD.md 1.1.0 §6.1-6.5（命名规范 / SSOT 红线 / 执行纪律 / 新模块 checklist / 双基线关系）。
- docs/standards/database/database-design.md 1.1.0 §9.1（增量变更唯一入口 = 归属模块 db/migration/）。
- .agent/rules/db-schema-sync.md glob 已覆盖 **/db/migration/**/*.sql，四步闭环对 Flyway SQL 同样强制。
- AGENTS.md 技术栈表新增「数据库迁移 | Flyway」行 + 四步闭环红线补新模块规范。

## 验证基线

- mvn -s .mvn/settings-v2.xml test-compile：BUILD SUCCESS（11 模块）。
- 单测：admin-auth 38 / admin-log 56 / common 63 全过（Testcontainers MySQL 正常）。
- verify_agents.py 1852 项 PASS 退出码 0（admin-auth 修正后复跑）。
