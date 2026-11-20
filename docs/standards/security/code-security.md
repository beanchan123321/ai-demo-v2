---
id: SPEC-CODE-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 代码开发安全规范

规划对象：Security；来源：v1《代码开发安全规范》与国网安全规范符合性评审 344 条（蓝线/EPRI219-2024/渗透报告用例三源交叉），经 Bean 明确批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。既有 security 领域规范继续适用，冲突取更严者；存量代码按变更即整改原则处理（改到哪行，哪行达标）。

## 1. 目的和适用范围

适用所有提交到本仓库的代码（Java 后端、Vue 前端、SQL、配置），人工与 AI 代理生成代码同等约束。触发：新增接口、SQL、表结构、依赖、前端页面或加密/凭据相关改动。责任单元：security_engineer；协作：java_developer、vue_developer、code_reviewer。

输入：需求与设计、依赖清单、数据模型、网关路由与权限矩阵。

输出：安全评审记录、静态扫描结果、渗透自查清单、例外登记。

## 2. 适用技术栈与事实源

Spring Boot 4.1.2/JDK25/原生 MyBatis/Vue3 多模块（AGENTS.md 基线）。国密 SM4/SM3 与 BCrypt 为既定口径；CI 静态门禁与凭据扫描工具链按 docs/quality/TOOLCHAIN.md 接线状态如实报告，未接线不得宣称已机械执行。依赖基线事实源：docs/security/deps-baseline.csv；评审源文件：docs/security/gw-sec-compliance-matrix.xlsx（344 条 sheet 与 F 列合并条目）。

## 3. 设计原则

P0 红线阻断、P1 强制、P2 推荐；例外等于书面理由加补偿控制的登记，不是违规漂白；新增默认拒绝；不引入 Weblogic/Struts2/Jboss/RMI 类重中间件组件；先复用既有安全设施再新建。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-CODE-SECURITY-01 | P0 | 禁止硬编码任何凭据与弱兜底值，凭据一律环境变量或 .env 注入且缺失即启动失败 | 凭据扫描零字面量与缺失启动路径核验 |
| SPEC-CODE-SECURITY-02 | P0 | SQL 一律参数绑定，Mapper XML 禁止美元占位，动态排序表名走白名单映射，JDBC URL 库名主机标识符白名单 | Mapper 审查与 SQL 注入用例测试 |
| SPEC-CODE-SECURITY-03 | P0 | 禁止执行外部命令，系统与网卡信息用纯 Java API，确需外部命令先过安全评审 | 命令执行点扫描与评审记录 |
| SPEC-CODE-SECURITY-04 | P0 | 出站 URL 协议白名单加内网网段黑名单加解析后实际 IP 复验，校验每次请求执行不缓存 | SSRF 用例与 DNS 重绑定测试 |
| SPEC-CODE-SECURITY-05 | P0 | 禁止 Base64、URL 编码或 MD5 冒充加密，口令与敏感字段走国密上行加密链路 | 传输加密核验与明文传输渗透用例 |
| SPEC-CODE-SECURITY-06 | P0 | 授权判定 fail-closed，path 或 method 为空即 403，权限精确或前缀匹配，按 ID 操作带主体与资源归属双条件防越权 | 授权矩阵走查与横向越权测试 |
| SPEC-CODE-SECURITY-07 | P1 | 注入防护覆盖 XSS 富文本过滤、路径遍历归一化校验、文件上传三重白名单加 UUID 命名、安全随机数与反序列化禁多态 | 注入类渗透用例与代码审查 |
| SPEC-CODE-SECURITY-08 | P1 | 口令策略服务端强制 BCrypt 存储，失败锁定，注销令牌拉黑，会话空闲超时服务端兜底，Token 不进 Cookie 与 URL | 认证与会话用例核验 |
| SPEC-CODE-SECURITY-09 | P0 | 凭据出参一律掩码且任何响应不回传密码（加密态也不允许），PII 最小化采集展示脱敏导出审计 | 出参审查与响应字段扫描 |
| SPEC-CODE-SECURITY-10 | P1 | 异常统一友好提示加 traceId，响应与日志禁堆栈路径 SQL 版本内网地址，日志输入清洗防伪造 | 异常路径抽查与日志审查 |
| SPEC-CODE-SECURITY-11 | P1 | 外部输入定上限，超时显式，线程池有界拒绝策略，缓存有上限，资源释放完整 | 代码审查与资源上限核验 |
| SPEC-CODE-SECURITY-12 | P1 | 定时任务集群锁，长任务 CAS 抢占，并发写用唯一约束或行锁，禁止查后写竞态 | 并发用例与代码审查 |
| SPEC-CODE-SECURITY-13 | P1 | SQL 开发与 DDL 红线：禁 SELECT 星号与无条件 DML，分页显式列，表连接上限，类型禁区，双时间列与 COMMENT 齐备，变更脚本前缀与回滚归档 | SQL 审查与 DDL 脚本核对 |
| SPEC-CODE-SECURITY-14 | P1 | 前端安全：写请求体传参，禁未过滤 HTML 渲染与动态执行，验证码一次性加限流，前端不存密钥不回显明文密码 | 前端静态扫描与渗透用例 |
| SPEC-CODE-SECURITY-15 | P1 | 新增或升级依赖进基线评审，镜像禁 latest，可部署服务统一长整型字符串序列化 | 依赖基线比对与构建审查 |

## 5. 实施步骤与推荐做法

1. 设计阶段过权限矩阵与数据分类，标注涉密接口与字段。
2. 编码按规则表自检，提交前过自查清单（凭据/SQL/表结构/出参/输入/前端/并发/依赖/测试）。
3. 评审走静态扫描加人工抽查，P0 违规打回，P1 限期整改。
4. 例外登记含理由、范围、补偿控制、期限与批准，过期复审，新增例外走评审登记。

## 6. 禁止事项、失败及例外

禁止硬编码凭据与弱兜底；禁止子串权限匹配兜底放行；禁止 Base64/MD5 冒充加密；禁止透传原始异常与堆栈；禁止未登记例外上线；禁止引入重中间件组件。例外记录规则 ID、理由、风险、补偿控制、负责人、期限与用户批准来源；v1 存量豁免清单不自动沿用，v2 随代码落地按同一格式另行登记。

## 7. 实施示例与反例

正常：新接口登记 api_path、服务内二次校验归属、写操作审计注解、出参掩码、依赖进基线评审。

反例：网关放行即认为安全；前端隐藏字段代替服务端剥离；调试堆栈进响应；`${JWT:changeme}` 弱兜底；验证码可复用。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、maven、agent-system。CI 静态门禁（美元占位、SELECT 星号、命令执行、trustAll、弱随机、凭据字面量、调试输出、v-html、innerHTML、eval）与增量基线机制在接线前以人工清单执行并如实记 NOT_RUN，接线后机械阻断新增违规。渗透送测按 SPEC-PROJECT-SECURITY-16 自查。证据目录：.artifacts/agent-system/<task>/code-security/。可判定验收：P0 零违规、P1 有整改计划或例外登记、扫描与渗透自查留痕。

Workflow：docs/workflows/security-audit.md。命令 ID：tool-probe、java-verify、system-verify。

## 9. 版本、评审及维护

1.0.0 · 2026-11-21 · APPROVED · Bean 批准 v1 安全资产并入 v2（本会话明确指示，含 Excel 源文件同步）；批准记录见 docs/agents/approvals/ADV-12-approved.json。v1 源规范只读留档；v2 速查版 docs/security/v1-security-baseline.md。后续实质修改产生新 DRAFT 版本。关联领域总则：docs/standards/security/STANDARD.md；SQL 运维视角见 SPEC-DBA-OPERATIONS，依赖扫描门禁见 SPEC-DEPENDENCY-SECURITY，交叉以更严者为准。
