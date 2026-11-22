# ADV-78 交付报告：data-warehouse / data-bi 迁移收尾（V1.0 基线）

执行单元：java_developer（/root/backend_dw_bi）· 2026-11-22 · 主控指令顺序 a-b-c-d 全部完成

## 1. 交付物清单与规模

| 交付物 | 规模 |
| --- | --- |
| api/data-warehouse/src | 205 文件 / 25,456 行（Java 188 文件 23,841 行；mapper XML 14 文件 1,003 行） |
| api/data-bi/src | 124 文件 / 12,334 行（Java 106 文件 11,132 行；mapper XML 15 文件 1,128 行） |
| api/data-warehouse/src/main/resources/db/dw-bi-schema.sql | 566 行：data_warehouse 13 张 dw_* 表 DROP+CREATE 终态 + GRANT |
| api/data-bi/src/main/resources/db/bi-menu-permissions.sql | 25 行：sys_user 库 BI/DW 菜单 12 条 + 权限 55 条（INSERT IGNORE）+ USE sys_user |
| api/pom.xml / 根 pom.xml | 模块接线（与并行单元共享改动，主控统一收口） |

包名保持 V1：com.aidemo.api.warehouse / com.aidemo.api.bi。

## 2. 步骤 a：注释基线 V1.0 清理

- 脚本：.artifacts/dw-bi-comment-clean.py（v3：Java/XML 行内、行尾、多行块标签剥离，双重嵌套标签 4 轮循环剥离，行长度 sanity，残引自检跳过）。
- 写盘：309 文件（dry-run 0 残留后 --apply）。
- 统计：Java 行尾剥壳保留业务叙述 1,246 处（Sonar 叙事 1 处删除）；XML 保留叙述 52 处；含 javadoc 收尾合并与全角括号收尾吸附。
- 复核：rg 'AI-GEN|@author|@date|【日期FIX】' 两模块 0 命中；29 个 mapper XML python minidom 全量 well-formed（0 bad）。
- 证据：.artifacts/dw-bi-comment-stats-all.json / dw-bi-comment-audit-all.json / dw-bi-comment-preview-all.txt / dw-bi-xmlcheck2.py。

## 3. 步骤 b：SQL 整合（Bean 拍板口径：V1 真实库导出直拼）

来源：.artifacts/mysql-export/dw-bi/ 三份 mysqldump（2026-11-22）。

- dw-bi-schema.sql：13 张 dw_* 表（dw_dataset_digest / dw_dataset_field / dw_dataset_field_meta / dw_dataset_group / dw_dataset_join / dw_dataset_recommend / dw_dataset_table / dw_datasource / dw_materialized_table / dw_published_api / dw_seatunnel_job / dw_sync_restart_batch / dw_sync_task）；排除两库各含的 sys_scheduler_job_slot（admin 字典已有）；utf8mb4 保持；GRANT data_bi / data_warehouse 最小权限段按 V1 init.sql:2486-2487 权威口径。
- bi-menu-permissions.sql：菜单白名单 850/852/853/854/855/856/857/858/859/860/364000000000000001/364000000010000001；权限按 api_path 命中 /api/bi/** 或 /api/warehouse/** 及按钮码 bi:*、warehouse:*、role-group:home-panel 过滤共 55 条（1250-1268、1269-1286、1417-1420、1441、366...01、369...310-346、3765740...001-013/019 数据权限配置段）；INSERT IGNORE 幂等（沿用 V1 zz 脚本先例）；其余模块菜单/权限行未带入。
- 不写 CREATE DATABASE / USE data_warehouse / USE data_bi（建库由部署侧 init 链负责）；USE sys_user 保留（种子目标库）。
- 装配脚本：.artifacts/sql-build.py（可复现，计数见 .artifacts/sql-build-report.json）。

## 4. 步骤 c：编译验证

命令：mvn -s .mvn/settings-v2.xml -pl api/data-warehouse,api/data-bi -am compile
退出码 0；关键行：

    ai-demo ............ SUCCESS [ 13.832 s]
    common ............. SUCCESS [  6.593 s]
    api ................ SUCCESS [  1.411 s]
    data-warehouse ..... SUCCESS [  9.144 s]
    data-bi ............ SUCCESS [  6.366 s]
    BUILD SUCCESS  Total time: 38.180 s  Finished 2026-11-22T19:21:17+08:00

日志：.artifacts/dw-bi-compile2.log；退出码：.artifacts/dw-bi-compile-exit2.txt。

## 5. 真实库 vs 迁移链差异清单（Bean 要求新增）

1. dw_seatunnel_job 命名：真实库为 dw_seatunnel_job（单下划线，与迁移链同形；交接摘要曾提示双层下划线差异，实测两口径一致，以真实库 dump 为准落盘）。
2. bi_panel_publish_user：迁移链 DDL 缺失，真实库存在（雪花 ID 主键 + uk_user_target），已随 dump 补齐。
3. bi_user_favorite：迁移链 v6.3 有建表但交接清单未列，真实库存在，已随 dump 纳入（16 张 bi_* 表全量）。
4. 菜单代次：真实库为 857 驾驶舱体系（852/853 挂 857，新增 364000000010000001 数据权限配置菜单 + 3765740...001-019 权限段）；init.sql 960 体系（1283+ 权限、bi:filter:*、bi:favorite:*、bi-template-api-paths 动态段）为旧代设计稿，未采用。
5. 权限种子差异：真实库无 2026-10-28 按钮修复段的动态 SQL（按菜单 path 动态取号），落盘为固定 ID 369400000000000310-316 静态行；bi:template:detail/usages/use/import（init.sql 3026 动态段）在真实库对应 376574000000000010-013/019。
6. 角色绑定：sys_role_menu / sys_role_permission 不在本次导出范围，两份种子不含角色绑定（见 TODO）。
7. bi_panel_publish_user 表 COMMENT 在 V1 真实库即为 mojibake（乱码字节序列），忠实保留 dump 原文，未改写。
8. bi_panel_template 3 条预置模板种子（3796000...）为数据行非结构行：真实库 --no-data dump 不含；按 Bean 结构/基础数据从真实库抄口径未落入终态 SQL（数据种子走独立数据链路时补）。

## 6. TODO / 风险

- SCA 2025.1.0.0 无 Spring Boot 4.2 官方适配声明（既有已知风险点，非本任务引入）。
- spring.nacos.* config 前缀需部署侧凭据注入。
- BI 到 DW 走 lb:// + @LoadBalanced RestClients（Nacos 服务发现）；DW 到 BI / Monitor 为直连 RestClients，部署需可达。
- gateway 已有 /api/warehouse/**、/api/bi/** 路由，本任务未改 gateway。
- pom.xml / api/pom.xml 与并行单元共享，主控统一收口提交。
- 角色绑定（sys_role_menu/sys_role_permission）与 bi_panel_template 预置模板数据种子未包含在终态 SQL（导出范围/口径限制，见第 5 节 6/8 条）。
- DICTIONARY 静态段与真实库对账由主控另行安排（本任务未改 docs/** 业务文档）。

## 7. 独立复核入口

- 注释清理：两模块跑 rg 'AI-GEN|@author|@date' 应 0 命中；py -3 -X utf8 .artifacts/dw-bi-xmlcheck2.py 应输出 xml_total:29 bad:0。
- SQL：对照 .artifacts/mysql-export/dw-bi/ 三份 dump 与 .artifacts/sql-build-report.json 复核表/行清单。
- 编译：重跑第 4 节命令应 BUILD SUCCESS。
