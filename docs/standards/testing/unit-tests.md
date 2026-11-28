---
id: SPEC-UNIT-TESTS
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: ai_test_engineer
---

# 单元测试规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

JUnit5和已有框架下的业务规则单测。触发：纯业务逻辑、边界或缺陷修复。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：业务不变量、实现和依赖边界。

输出：行为单测与Surefire报告。

双轨口径：JaCoCo 1% 为存量防回归下限；新增/修改核心业务逻辑必须补正常、边界、异常三类单测，覆盖成功路径、非法边界与异常分支，不以空门槛宣称通过。

双轨口径：JaCoCo 1% 为存量防回归下限；新增/修改核心业务逻辑必须补正常、边界、异常三类单测，覆盖成功路径、非法边界与异常分支，不以空门槛宣称通过。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UNIT-TESTS-01 | MUST | 测试公开可观察行为和业务不变量，避免复制同一算法做期望 | 期望来源是AC而非实现 |
| SPEC-UNIT-TESTS-02 | MUST | 每个测试聚焦清晰场景，命名描述条件和结果 | 失败能定位业务条件 |
| SPEC-UNIT-TESTS-03 | MUST | 只mock外部边界，数据库SQL/事务需另用集成测试 | 报告清楚mock范围 |
| SPEC-UNIT-TESTS-04 | MUST | 覆盖成功、非法边界、异常和副作用次数 | 失败条件能触发断言 |
| SPEC-UNIT-TESTS-05 | MUST | 隔离时钟、随机、文件和网络，无顺序依赖 | 离线/重跑结果稳定 |
| SPEC-UNIT-TESTS-06 | MUST | mock断言关注关键副作用，避免绑定无关内部调用 | 重构内部实现不无故破测 |
| SPEC-UNIT-TESTS-07 | MUST | 执行mvn verify确认真实发现数；JaCoCo1%是下限不是充分覆盖 | Surefire/JaCoCo实际报告 |
| SPEC-UNIT-TESTS-08 | MUST | 没有业务变更不为数量写无意义测试；回归测试应先复现缺陷 | 新增测试有捕获价值 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 找可独立业务单元和关键不变量
3. 组织输入/动作/断言，隔离真实外部依赖
4. 运行相关测试与verify，查看发现数及覆盖盲点
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

零发现、忽略或跳过标未验证；不通过降低覆盖阈值修复。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

权限决策函数给定错误租户返回拒绝且没有写副作用；异常分支保留原cause。

### 异常或反例

对每个getter写重复断言拉高数量，或mock所有内部方法只验证方法被调用。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：单测可稳定复跑、负例有效、范围和mock局限明确，真实报告含非零发现。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





