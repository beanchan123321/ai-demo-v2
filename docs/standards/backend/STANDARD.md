---
id: STD-BACKEND
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: java_developer
---

# Java 后端领域总则

## 1. 目的和适用范围

JDK25 / Spring Boot 4.2.0 / Spring AI / MyBatis。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| Java 编码 | `docs/standards/backend/java-coding.md` | Java/Spring/MyBatis 实现 |
| Spring Boot 开发 | `docs/standards/backend/spring-boot-development.md` | Java/Spring/MyBatis 实现 |
| 数据访问 | `docs/standards/backend/data-access.md` | Java/Spring/MyBatis 实现 |
| 事务 | `docs/standards/backend/transactions.md` | Java/Spring/MyBatis 实现 |
| 异常和日志 | `docs/standards/backend/exceptions-and-logging.md` | Java/Spring/MyBatis 实现 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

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

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [Java 编码规范](java-coding.md)：8条规则，java_developer，feature-development
- [Spring Boot 开发规范](spring-boot-development.md)：8条规则，java_developer，feature-development
- [数据访问规范](data-access.md)：8条规则，java_developer，feature-development
- [事务规范](transactions.md)：8条规则，java_developer，feature-development
- [异常和日志规范](exceptions-and-logging.md)：8条规则，java_developer，feature-development

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：PlatformInfo.current 的名称/版本与 displayName 用 JUnit 断言；只变文档无需镜像实现的单测。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（MyBatis / 事务 / 异常）

```java
// ✅ 推荐：构造注入 + MyBatis #{} 参数化 + 明确事务边界
@RequiredArgsConstructor
@Service
public class DocService {
    private final DocMapper docMapper;

    @Transactional
    public Doc create(DocCreateCmd cmd) {
        docMapper.insert(cmd); // Mapper XML 使用 #{param}，禁止 ${}
        return docMapper.selectById(cmd.getId());
    }
}
```

```java
// ❌ 禁止：${} 拼接注入、同类自调用事务失效、吞异常返 null
@Service
public class BadDocService {
    @Autowired DocMapper mapper; // 应构造注入

    @Transactional
    public void save(Doc doc) { innerSave(doc); } // 自调用不走代理，事务失效

    public Doc find(String name) {
        try {
            return mapper.selectByName("${name}"); // SQL 注入
        } catch (Exception e) {
            return null; // 吞异常
        }
    }
}
```

## 8. 工具、验证和证据

java-compile 与 java-verify；读取 Surefire 发现数和 JaCoCo，而非仅退出码。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


