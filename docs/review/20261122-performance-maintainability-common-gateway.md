# 代码审查报告 · 性能与可维护性维度（common + gateway 主审）

任务：LOCAL-20261122-REVIEW-V1ITERATION
审查者：code_review_reports（主审）/ 实现者：java_developer 等单元（审查者与实现者分离）
日期：2026-11-22
规范依据：SPEC-CODE-QUALITY-01/02/04（复杂度阈值以批准规则为准，未配置不编造 Sonar 阈值）、SPEC-CODE-REVIEW-02
范围：common/src/main/java + gateway/admin-gateway/src/main/java
基线：git HEAD 278cea2，main 分支

## 结论摘要

性能维度发现 2 项 P3，可维护性维度发现 3 项 P3、2 项核实通过记录。common/gateway 代码整体可维护性良好：架构债 A7（ObjectMapper 统一工厂）已收敛、过滤器职责单一、注释解释「为什么」而非复述代码。

## 性能发现

### PERF-01 GlobalLogFilter 每请求构建审计消息 JSON（P3 · 既有债务）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/GlobalLogFilter.java:98-129
- 触发条件：全量流量下每请求执行 HashMap 构建 + ObjectMapper 序列化（AuditLogSender 异步发送，序列化在响应线程内）。
- 现状分析：序列化本身轻量（10 字段 HashMap），RocketMQ asyncSend 异步不阻塞响应；但极端 QPS 下序列化 + UUID 生成仍占响应线程 CPU。
- 影响：可接受；如未来审计量成为瓶颈，可将序列化移入 AuditLogSender 重试线程。
- 分类：既有债务（低优先级优化点，不阻塞交付）。

### PERF-02 Sm4ResponseEncryptFilter 加密链路 9x 内存放大已有防护（核实通过）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/Sm4ResponseEncryptFilter.java:60-77（Content-Length 预判）、127-146（阈值透传）
- 现状分析：超阈值明文透传 + 有界 join + DataBufferLimitException 中断，B2-B1 整改到位，无无界缓冲。
- 分类：核实通过。

### PERF-03 AuthFilter WebClient 超时配置完整（核实通过）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/AuthFilter.java:85-92（connect 3s / response 5s）
- 现状分析：认证调用在关键路径，超时防 admin-auth 假死拖垮 event loop；timeout 错误不再兜底重试（181-185），避免双倍等待。
- 分类：核实通过。

## 可维护性发现

### MAINT-01 TlsSupport/ServletRequestUtil 混用 java.util.logging（P3 · 既有债务）

- 位置：common/src/main/java/com/aidemo/common/util/TlsSupport.java:21、common/src/main/java/com/aidemo/common/util/ServletRequestUtil.java:18
- 触发条件：全仓统一 SLF4J/logback，这两处 JUL 输出走独立 ConsoleHandler，格式、级别过滤、采集管道均不统一。
- 影响：日志治理一致性缺口；安全告警规则可能漏配（与安全报告 SEC-04 同源，此处从可维护性角度记录 TlsSupport 第二处）。
- 分类：既有债务。建议统一迁移 SLF4J。

### MAINT-02 gateway 过滤器类内注释密度高但解释性强（核实通过 · 正面记录）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/（各过滤器）
- 现状分析：注释普遍解释设计动机（为什么 fail-closed、为什么归一化、历史缺陷编号），非复述代码；对后续维护者价值高。
- 分类：核实通过（正面实践，供其他模块参照）。

### MAINT-03 JsonMapperFactory 与 JacksonConfig 职责分工清晰（核实通过）

- 位置：common/src/main/java/com/aidemo/common/util/JsonMapperFactory.java（内部 JSON 基线，不带 Long→String）、common/src/main/java/com/aidemo/common/config/JacksonConfig.java（HTTP 层 Primary mapper，带 Long→String）
- 现状分析：架构债 A7 已收敛，注释明确「内部往返保持数值原类型、前端长整型由 Jackson3Config 统一转字符串」；两处 Long→String 逻辑有轻微重复但有明确分工注释，可接受。
- 分类：核实通过。

### MAINT-04 AuthFilter 与 SecurityCheckFilter 白名单归一化逻辑重复（P3 · 既有债务）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/AuthFilter.java:437-464（normalizeWhitelistEntry + isWhitelistPath）、gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/SecurityCheckFilter.java:170-196（normalizeBypassPrefix + isBiPath）、Sm4DecryptFilter.java（isWhitelistPath 第三处同构）
- 触发条件：三处各自实现「trim + 去尾斜杠 + 段边界前缀匹配」，语义相同但代码独立。
- 影响：未来修改匹配语义（如新增通配符支持）需同步三处，漏一处即产生绕过面（这正是白名单匹配的敏感性所在）。
- 分类：既有债务。建议抽取 shared PathMatcher 工具类，三过滤器共用。

### MAINT-05 headerNames() 遍历 + HEADER_XSS_SKIP 大小写归一（核实通过）

- 位置：gateway/admin-gateway/src/main/java/com/aidemo/gateway/filter/SecurityCheckFilter.java:244-262
- 现状分析：Spring 7 HttpHeaders API 适配正确，跳过清单覆盖易误判头。
- 分类：核实通过。

## 复杂度与重复的量化说明

依据 SPEC-CODE-QUALITY-04：项目未配置复杂度/重复度阈值（无 Sonar 绑定），本报告不做编造性量化；上述 MAINT-04 为人工识别的结构性重复。Sonar 接入后应补跑并回填本节。

## 测试佐证（SPEC-CODE-REVIEW-05）

- common 模块：Tests run: 63, Failures: 0, Errors: 0（mvn -pl common,gateway/admin-gateway -am test，2026-11-22 23:52）
- gateway 模块：Tests run: 34, Failures: 0, Errors: 0（同上命令；AuthFilterSecurityTest 13、AuthFilterPathTest 5、ClientIpUtilTest 6、GlobalLogFilterSanitizeQueryTest 4、HttpMethodWhitelistFilterTest 6）
- 佐证口径：上述测试覆盖安全报告/正确性报告中「核对通过」项的主要断言面（白名单段边界、可疑路径、IP 解析、query 脱敏、SM4 MAC）。

## 未读部分与残留风险

- 业务模块性能面（连接池、批量导入、N+1）由子审 A/B 独立出具。
- 静态扫描（Sonar）未运行，SPEC-SONAR-RULES-01 BLOCKED 如实标注。
