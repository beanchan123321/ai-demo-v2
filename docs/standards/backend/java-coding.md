---
id: SPEC-JAVA-CODING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# Java 编码规范

规划对象：Backend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

ai.demo.v2下Java业务实现与单元测试。触发：Java功能、缺陷或代码质量修复。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、现有代码、POM和接口契约。

输出：最小Java改动、对应测试及验证记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-JAVA-CODING-01 | MUST | 遵循现有包结构和命名，类/方法表达业务意图，不为规范批量重排 | diff仅含任务必需文件 |
| SPEC-JAVA-CODING-02 | MUST | 保持职责单一，Controller负责协议，服务负责业务，Mapper负责SQL | 调用链和依赖可解释 |
| SPEC-JAVA-CODING-03 | MUST | 参数入口校验必填/范围/长度，业务不变量在服务层再次保证 | 非法边界与绕过入口测试 |
| SPEC-JAVA-CODING-04 | MUST | 集合/可空返回语义明确，禁止用null隐藏失败 | 空值、空集合和异常分别有测试 |
| SPEC-JAVA-CODING-05 | MUST | 共享可变状态受控，线程池/异步传播必要上下文并清理 | 并发和上下文串用检查 |
| SPEC-JAVA-CODING-06 | MUST | 资源用try-with-resources，线程/流/连接有关闭和超时 | 失败路径无资源泄漏 |
| SPEC-JAVA-CODING-07 | MUST | 依赖版本只由根POM管理，不引入MyBatis-Plus或无批准框架 | 依赖diff与POM核对 |
| SPEC-JAVA-CODING-08 | MUST | 注释解释业务原因和约束，禁止提交凭证/个人数据及大段无效注释 | 代码审查和敏感字面量检查 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 读调用方、业务不变量和测试确定最小改动
3. 实现并覆盖成功/失败/边界，复用既有类
4. 执行编译与verify，核对发现数和报告
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

编译/测试失败定位根因后修复，不加无关重构或跳过测试。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

健康响应验证显式区分200/UP与异常，辅助函数返回明确结果；新业务类保持ai.demo.v2既有边界。

### 异常或反例

catch(Exception)后return null，让调用方误以为空数据；为小修复更换ORM。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-compile、java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：编译通过，相关行为测试有正反例，资源/并发/权限影响已检查，diff范围符合任务包。

证据目录：.artifacts/agent-system/<task>/java-coding/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/backend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





