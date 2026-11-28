---
id: SPEC-SPRING-BOOT-DEVELOPMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# Spring Boot 开发规范

规划对象：Backend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Boot配置、依赖注入、接口与外部客户端。触发：Bean、配置或HTTP服务变更。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：application配置、POM、现有Bean和运行环境。

输出：实现、配置说明、启动与端点验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SPRING-BOOT-DEVELOPMENT-01 | MUST | 采用构造注入并避免循环依赖，配置类保持职责明确 | 启动上下文与循环依赖检查 |
| SPEC-SPRING-BOOT-DEVELOPMENT-02 | MUST | 配置使用外部化与明确默认，敏感值由环境/密钥机制注入 | 仓库无真实口令或可用Token |
| SPEC-SPRING-BOOT-DEVELOPMENT-03 | MUST | 记录配置优先级、profile和必需项，缺关键配置明确失败 | 缺失/错误配置负例 |
| SPEC-SPRING-BOOT-DEVELOPMENT-04 | MUST | HTTP使用DTO和校验，不直接暴露持久化实体及内部异常 | 响应字段与契约核对 |
| SPEC-SPRING-BOOT-DEVELOPMENT-05 | MUST | 外部HTTP/AI/存储调用配置连接/读取/整体超时、限流和有限重试 | 超时与不可用用例 |
| SPEC-SPRING-BOOT-DEVELOPMENT-06 | MUST | Actuator只暴露所需端点，health不泄漏内部详情，Prometheus按环境限制访问 | exposure与实际响应检查 |
| SPEC-SPRING-BOOT-DEVELOPMENT-07 | MUST | 文档依赖默认关闭，不新增公开文档路由 | application和路由回归 |
| SPEC-SPRING-BOOT-DEVELOPMENT-08 | MUST | 启动类和单模块打包保持，构建产物须可java -jar运行 | 真实jar启动、健康与停止记录 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对启用的自动配置和本地环境依赖
3. 实现Bean/DTO/配置并检查异常启动路径
4. verify后启动真实jar验证健康与资源清理
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

外部依赖不可用需隔离诊断与说明；不通过禁用安全/暴露所有端点让启动变绿。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

本地运行使用核实后的JAVA_HOME/bin/java.exe启动target可执行jar，检查health200/UP及prometheus指标后停止进程。

### 异常或反例

PATH java损坏仍声称应用已运行，或把management.endpoints.web.exposure.include改为*。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-compile、java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：配置、依赖注入、缺失配置和端点行为有证据，实际启动和退出可复验。

证据目录：.artifacts/agent-system/<task>/spring-boot-development/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/backend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





