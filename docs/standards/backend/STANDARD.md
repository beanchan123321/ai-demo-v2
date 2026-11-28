---
id: STD-BACKEND
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# Java 后端领域总则

## 1. 目的和适用范围

JDK25 / Spring Boot4.1 / Spring AI / MyBatis。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-JAVA-CODING-01 | 遵循现有包结构和命名，类/方法表达业务意图，不为规范批量重排 | diff仅含任务必需文件 |
| SPEC-JAVA-CODING-02 | 保持职责单一，Controller负责协议，服务负责业务，Mapper负责SQL | 调用链和依赖可解释 |
| SPEC-SPRING-BOOT-DEVELOPMENT-01 | 采用构造注入并避免循环依赖，配置类保持职责明确 | 启动上下文与循环依赖检查 |
| SPEC-SPRING-BOOT-DEVELOPMENT-02 | 配置使用外部化与明确默认，敏感值由环境/密钥机制注入 | 仓库无真实口令或可用Token |
| SPEC-DATA-ACCESS-01 | 统一原生MyBatis，不混用MyBatis-Plus扩展或自造ORM | POM与import检查 |
| SPEC-DATA-ACCESS-02 | 值参数使用#{...}绑定，动态表/列/排序仅允许可信白名单 | 恶意SQL输入负例 |
| SPEC-TRANSACTIONS-01 | 事务围绕最小业务不变量放在服务边界，明确传播/隔离/回滚条件 | 每项不变量对应事务内步骤 |
| SPEC-TRANSACTIONS-02 | 验证代理生效路径，避免同类自调用/非代理调用使注解失效 | 实际异常回滚集成测试 |
| SPEC-EXCEPTIONS-AND-LOGGING-01 | 区分参数、认证、授权、冲突、外部故障与内部错误并映射契约 | 每类错误有码和HTTP状态 |
| SPEC-EXCEPTIONS-AND-LOGGING-02 | 全局异常处理保留服务端原因，对外隐藏堆栈/SQL/内部路径 | 响应与日志分别断言 |

## 5. 推荐实施顺序与依赖

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [Java 编码规范](java-coding.md)：8条规则，java_developer，feature-development
- [Spring Boot 开发规范](spring-boot-development.md)：8条规则，java_developer，feature-development
- [数据访问规范](data-access.md)：8条规则，java_developer，feature-development
- [事务规范](transactions.md)：8条规则，java_developer，feature-development
- [异常和日志规范](exceptions-and-logging.md)：8条规则，java_developer，feature-development

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：PlatformInfo.current 的名称/版本与 displayName 用 JUnit 断言；只变文档无需镜像实现的单测。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

java-compile 与 java-verify；读取 Surefire 发现数和 JaCoCo，而非仅退出码。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


