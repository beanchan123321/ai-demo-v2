---
id: SPEC-JAVA-CODING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: java_developer
---

# Java 编码规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

ai.demo.v2下Java业务实现与单元测试。触发：Java功能、缺陷或代码质量修复。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：任务包、现有代码、POM和接口契约。

输出：最小Java改动、对应测试及验证记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

编译/测试失败定位根因后修复，不加无关重构或跳过测试。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

健康响应验证显式区分200/UP与异常，辅助函数返回明确结果；新业务类保持ai.demo.v2既有边界。

### 异常或反例

catch(Exception)后return null，让调用方误以为空数据；为小修复更换ORM。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：编译通过，相关行为测试有正反例，资源/并发/权限影响已检查，diff范围符合任务包。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/backend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





