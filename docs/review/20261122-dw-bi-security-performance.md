# 20261122 dw-bi 安全与性能审查报告（子审 B）

- 审查对象：api/data-warehouse SQL 注入/SSRF/JDBC 注入/公开 API 面 + api/data-bi 公开链接链路/限流/模板导入
- 执行者：主审（B2 自担，子代理并发槽不足）+ BI 安全面自查；机械扫描基线见 .artifacts/agent-system/LOCAL-20261122-REVIEW-V1ITERATION/sub-dw-bi/
- 日期：2026-11-22 ~ 11-23 · 未改任何业务代码
- 原始证据：dw-sec/（findings.md + evidence.md）、bi/security-findings.md

## 统计

| 严重度 | DW 数量 | BI 数量 |
|---|---|---|
| P0 | 0 | 0 |
| P1 | 1 | 0 |
| P2 | 3 | 0 |
| P3 | 3 | 1 |
| 误报澄清 | 1 | 2 |

全部为既有债务（v1→v2 迁移无逐 commit 基线），0 新增改动引入。

## 一、SQL 注入与数据面（data-warehouse）

### DW-SEC-01 · P1 参数注入器引号内退化路径逃逸
- 位置：api/data-warehouse/src/main/java/com/aidemo/api/warehouse/service/SqlParamInjector.java:122-142,177-183
- 触发条件（三合一）：\${param} 占位符位于双引号字符串字面量内（注释自举的真实用例 numbers("number" = "\${days}")）+ 参数 type=numerical（裸拼无校验）或 type=text 且值含双引号/反斜杠 + 攻击者提供运行值（登录用户经 chart/data，或公开链接链路经 sqlParams 透传）。
- 影响：值中 " 提前闭合字面量，后续文本成为活 SQL；执行 SQL（真实值版）不过 BiSqlValidator（ChartDataServiceImpl.java:477-489 只校验哑值版），三层校验被完整绕过。
- 缓解事实：绑定主路径（引号外）安全；customFilter 路径 escapeValue 含反斜杠转义不受影响；buildDbConditions 方言感知转义不受影响。
- 测试盲区：SqlParamInjectorTest 六个用例无引号内退化路径覆盖。
- 分类：既有债务。

### DW-SEC-02 · P2 JDBC 数据源无 DNS 解析后校验（TOCTOU）
- DorisProvider.java:259-269,280-318；MysqlProvider.java:202-204；PostgreSQLProvider.java:345-364。
- requireHost 字符串级校验时解析为公网、DriverManager 建连时解析翻转为内网即绕过。对照：ApiProvider 已用 SAFE_DNS 钉扎关闭同一窗口（ApiProvider.java:610-633），JDBC 三 Provider 未对齐。

### DW-SEC-03 · P2 SSRF 白名单前缀匹配过宽
- JdbcUrlSanitizer.java:195-217：host.startsWith(allow) 使 192.168.1.evil.com 命中 192.168.1. 前缀白名单。需配合可控域名，单独利用难度高。

### DW-SEC-04 · P2（原编号 04，降级说明）SeaTunnel database 字段无标识符校验
- SeaTunnelJobManager.java:171,175,308-310,251,366：hostname 过 requireHost 但 database 未过 requireIdentifier，可携带 ?&/ 改写作业 base-url；前提是能编辑数据源（管理员面），维持 P2。
- 关联：CdcSyncJobBuilder（HOCON 文本模板）为死代码，无调用方，建议删除（DW-SEC-07·P3，CdcSyncJobBuilder.java:14-49）。

### DW-SEC-05 · P3 发布守卫 info 解析失败跳过校验
- PublishedApiParamGuard.java:87-94：fail-open，与 BiSqlValidator fail-closed 口径不一致；运行期仍会失败，实际不可利用。

### DW-SEC-06 · P3 api_code 生成 check-then-insert 竞态
- PublishedApiServiceImpl.java:286-292；DDL 已有 uk_api_code 唯一键兜底（dw-bi-schema.sql），竞态表现为插入报错而非重复码。

### DW-SEC-08 · 误报澄清
- ApiProvider \${pageToken}/\${pageSize} 为引擎内部分页变量替换（非用户输入拼 SQL）；60+ 处 \${} 为 Spring @Value 与注释。mapper XML（15 文件）0 处 \${}。

## 二、SSRF（API 数据源）——达标面

- 出站点统一漏斗 buildRequest（ApiProvider.java:387-393）：checkStatus/fetchApiData（含游标分页每页）/batchTestAll/fetchRawJson 全覆盖。
- DNS 钉扎 SAFE_DNS（:616-633）：解析→逐 IP 校验→建连只用校验后地址，DNS rebinding TOCTOU 已关闭；重定向后再建连同样走钉扎。
- 硬红线（环回/链路本地/CGNAT/任意本地）永不放行（:661-673）；内网与 ULA 需 warehouse.datasource.internal-whitelist 白名单（与 JDBC 共用）。
- OAuth2 tokenUrl 同口径校验（:575-580）；TOKEN_CACHE Caffeine 有界（SEC-025）。
- 例外：OAuth2 失败日志打印 tokenUrl（:606）——URL 本身即配置项，非凭据，风险可忽略。

## 三、公开 API 面（data-warehouse）

- /api/warehouse/open/** 网关白名单免 JWT；token 摘要+盐校验（定长比较）、历史明文行透明升级；失败预算 Redis 限流（apiCode 维度 SHA-256 键，防 XFF 伪造与键注入）；pageSize 钳制 1000；出参 sanitize 剔除 token/tokenHash/tokenSalt。
- PublishedApiParamGuard 发布/编辑/启用三入口闭环（USER_CONTEXT_SYSTEM_KEYS 清单与 SqlParamInjector 一致，NOW/TODAY 正确豁免）。

## 四、data-bi 公开链接链路

### BI-SEC-01 · P3 限流键信任 X-Forwarded-For 最左侧值
- PublicLinkRateLimitFilter.java:63-70：网关未覆盖 XFF 时可伪造轮换绕过 300 次/分钟限流；LinkServiceImpl.currentClientIp 同一假设。需与网关配置联动核实（网关属主审范围）。

### BI-SEC-02/03 · 误报澄清与关联项
- 匿名 customFilter 透传：下游字段白名单+参数绑定兜底，注入面不成立。
- sqlParams 透传（PanelController.java:206-240）：无独立新增漏洞，但为 DW-SEC-01 的取值通道；DW-SEC-01 修复后此面即安全。

## 五、守卫覆盖面结论

| 守卫 | 覆盖 | 缺口 |
|---|---|---|
| BiSqlValidator | AST 白名单+系统对象拒绝+危险函数拒绝三层；注释/换行拆词/大小写绕过已封；calc expression fail-closed | 字符串字面量内双引号语义依赖 Doris sql_mode 未显式声明 |
| SqlParamInjector | 主路径 ? 绑定 + 方言感知转义 | 引号内退化路径（DW-SEC-01），无测试覆盖 |
| PublishedApiParamGuard | 三入口闭环 | info 解析失败 fail-open（P3） |
| ApiProviderSsrf | 钉扎+统一漏斗+硬红线 | 该面达标 |
| JdbcUrlSanitizer | host 正则+危险驱动参数禁用+超时兜底 | DNS TOCTOU（DW-SEC-02）+ 前缀匹配（DW-SEC-03） |

## 六、data-bi 守卫达标证据

- 公开链接：IDOR 双层写权限校验（PanelController.java:492,517 + LinkServiceImpl.java:160）；32 字节 SecureRandom token；BCrypt+8 位强度+5 次/15 分钟 Redis Lua 原子失败预算；有效期 30 天默认/90 天上限；旧链接无快照拒绝。
- LinkVO 脱敏：pwd 哈希不回传（pwdSet 布尔）。
- PanelTemplateZipUtil：条目数/单条目/累计三重预算+全程内存不落盘+template.json 精确匹配（无 zip slip 面）。
- 限流脚本 INCR+EXPIRE Lua 原子，Redis 不可用放行（可用性优先，与 open-api 限流同口径）。

## 七、性能维度摘要

### DW
- DW-P1 · P2 DatasetController.java:189-216 导出分页循环每页完整查询含 COUNT，最多约 2097 次后端查询（与事务报告 F-10 同源，按维度归档）。
- 其余 N+1/分页问题归事务报告 F-11/F-14/F-16（事务边界关联），本报告不重复计。

### BI（自查，均有界或有注释声明）
- ChartServiceImpl.java:141-143 touchedPanelIds 循环 refreshPublishedContent：面板数个位数量级，有界。
- AiAnalysisServiceImpl.java:40-47 引用看板逐条短路判定：注释明示个位数，可接受。
- PanelServiceImpl.markCanEdit 树递归：内存计算，无 N+1。
- MeetingBoardServiceImpl 双层循环为内存矩阵构建，无查询。
