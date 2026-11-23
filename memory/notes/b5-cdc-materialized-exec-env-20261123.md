---
topic: B5 CDC/物化链执行环境与 harness 陷阱
conclusion: Doris 双账号密码不一致与 V2 缺 V1 种子数据源是 v2 环境两类高频断点；DESCRIBE 多行解析与批次顺序是测试脚本自身两大陷阱
source: LOCAL-20261122-TEST-EXEC-B5（TC-REQ03/04 执行批次）
last_verified: 2026-11-23
class: environment
---

# B5 CDC/物化链执行环境与 harness 陷阱

## 现状

B5 执行 TC-REQ03（SeaTunnel 同步任务）/TC-REQ04（Doris 物化表）时，run1 全链 500（SeaTunnel 提交 Access denied），run2 REQ-04 全链 500（Doris 数据源不存在 id=341499420199616512），run3 pass=25，retest 后 27 PASS/0 FAIL。

## 根因

1. Doris 认证双账号不一致：root@localhost 带密码、root@% 空密码，与 ops/.env DORIS_PASSWORD 期望不符——远程 JDBC（SeaTunnel 172.30.0.15 / data-warehouse / 测试容器 172.30.0.4）全部被拒；容器本地客户端（doris-fe 内 127.0.0.1）命中的是 root@localhost 故带密码成功，易误判为「远程也应该成功」。
2. 物化链硬编码依赖种子数据源：MaterializedTableRefreshService.java:67 与 ApiSourceRefreshScheduler.java:63 固定 DORIS_DATASOURCE_ID=341499420199616512（V1 雪花 ID），V2 初始库无该行；凭据可用明文插入，data-warehouse 重启时 DatasourceSecretMigration（ApplicationRunner）自动 SM4 加密。
3. harness 陷阱：docker exec 多行输出被 PowerShell join 后按行解析只剩首 token（DESCRIBE 列清单失真）；restart-all-cdc 批次未终态就提交下一批次会被 CAS 拒绝（这是被测行为不是缺陷）。

## 结论

- 环境修复范式：doris-fe 内 SET PASSWORD FOR 'root'@'%' 对齐 env；V1 种子行可从 ai-mysql（root 密码见容器 env）data_warehouse.dw_datasource 提取补种，中文名/描述经 UTF-8 hex 直写防 mojibake。
- 测试脚本写法：Doris 多行结果按行数组处理（docker exec 直接返回行数组，不要再 join 后 split）；依赖前置批次终态的段落在提交前加 precheck 轮询。
- 统计口径：B5 最终 27 PASS / 2 NOT_RUN / 1 BLOCKED / 0 FAIL；DEV-REQ03-04（零增长退避未实现）、DEV-REQ04-01（mat_ 前缀不强制）、DEV-REQ04-03（中间插列恒追加）三项为文档-代码偏差，非缺陷。

## 复用条件

- 任何涉及 SeaTunnel/Doris 远程 JDBC 的联调或测试前，先验证 root@% 远程认证（SELECT 1 over 9030），不要用容器本地客户端结论外推。
- 再造 V2 数据或补 V1→V2 种子时，检查硬编码 DORIS_DATASOURCE_ID 的两个服务文件；凭据迁移交给 DatasourceSecretMigration，不手写 ENCv1。
- 写 Doris 断言类测试脚本时复用 b5-retest-seg9.ps1 的 Get-DorisLines 行数组模式；restart-all-cdc 相关用例复用 SEG-5 precheck 模式。
