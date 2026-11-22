-- Doris 运行时配置落档（docker-compose 之外的运行时配置，重建环境后按需执行一次）。
-- 这些配置存储在 Doris FE 元数据/内存中，无法进 docker-compose，此处留档防止重建环境后丢失。

-- 1) 工作负载组内存：默认约 921MB，大表物化刷新 INSERT（百万行大文本，需 1.4GB+）
--    会被 "FullGC release wg overcommit mem" 取消。调到 BE mem_limit(6144M) 的 30%。
ALTER WORKLOAD GROUP normal PROPERTIES ('memory_limit' = '30%');

-- 2) Nereids 查询规划超时：物化刷新大查询（多聚合子查询 JOIN 百万行表）默认 30s 规划超时，
--    刷新失败报 "Nereids cost too much time ( > 30s )"。
--    已持久化在 doris/fe.conf（nereids_timeout_second = 180），由 docker-compose 挂载生效，
    -- 此处仅留档；若 fe.conf 挂载缺失，可执行：
-- SET GLOBAL nereids_timeout_second = 180;

-- 3)【可选】JDBC catalog：直连 MySQL 查询（2026-10-20 已弃用——
--    mt_meeting_room_ref_cdc_data 已由 binlog 实时同步 connect_status，
--    mat_meeting_info 的会场数聚合改用本地表，JDBC catalog 与 MySQL 视图
--    v_meeting_room_connect_agg 已删除）。如需恢复：
--    a) 确保 FE/BE 的 /opt/apache-doris/jdbc_drivers/ 有 mysql-connector-j-8.0.31.jar
--       （docker-compose 已挂载仓库 doris/jdbc_drivers 目录）；
--    b) 执行：
-- CREATE CATALOG mysql_meeting PROPERTIES (
--   'type' = 'jdbc',
--   'user' = 'ai_user',
--   'password' = '<ai_user 口令>',   -- 口令不落库，从密钥库取
--   'jdbc_url' = 'jdbc:mysql://ai-mysql:3306/meeting_management?useUnicode=true&characterEncoding=UTF-8&useSSL=false&serverTimezone=Asia/Shanghai',
--   'driver_url' = 'file:///opt/apache-doris/jdbc_drivers/mysql-connector-j-8.0.31.jar',
--   'driver_class' = 'com.mysql.cj.jdbc.Driver'
-- );
