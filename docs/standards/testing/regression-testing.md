---
id: SPEC-REGRESSION-TESTING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 回归测试规范

规划对象：AI Test；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

修复后风险回归与缺陷复测范围。触发：缺陷修复、共享组件或依赖变化。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：原缺陷、diff、调用者、历史用例和基线。

输出：回归矩阵、执行结果和未覆盖风险。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-REGRESSION-TESTING-01 | MUST | 先复现原缺陷并保存失败，不能仅看修复后绿灯 | 原输入与原始失败可查 |
| SPEC-REGRESSION-TESTING-02 | MUST | 范围来自影响图和共享依赖，区分必须/抽样/不适用 | 每选择有依据 |
| SPEC-REGRESSION-TESTING-03 | MUST | 相同数据/环境/版本条件复测，变化明确记录 | 修复前后可比较 |
| SPEC-REGRESSION-TESTING-04 | MUST | 新回归用例要抓同类风险而非只匹配一个错误字符串 | 邻近边界和负例覆盖 |
| SPEC-REGRESSION-TESTING-05 | MUST | 不靠增加retries隐藏不稳定，偶发失败单独定位 | 首次失败与重试全部保留 |
| SPEC-REGRESSION-TESTING-06 | MUST | 更改验证脚本后验证脚本本身，正反例和发现数正确 | 坏输入触发真实失败 |
| SPEC-REGRESSION-TESTING-07 | MUST | 报告未执行/阻塞和原因，部分通过不得总判全PASS | 矩阵状态无空白 |
| SPEC-REGRESSION-TESTING-08 | MUST | 通过后按新变化合理重跑，避免无变化反复扩大测试 | 复跑理由与源码摘要 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 复现原失败并确定影响范围
3. 固定目标和数据，执行原例及相邻风险
4. 核对新旧证据和残留项，交独立验收
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

不能复现记录条件差异；发现新问题建独立缺陷，不能删测试缩范围。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

健康401/404误判修复后，不仅测200，还测DOWN、坏JSON、媒体类型和重定向，要求真实Playwright退出非0。

### 异常或反例

只用成功响应测一次，删掉持续失败的负例后报告回归通过。

## 8. 验证、工具和交付验收

适用工具：repository、maven、playwright、newman、jmeter、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：health-regression、system-tests、api-smoke。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：原缺陷及相邻风险均有结果，首次失败/修复/复测和未覆盖可追踪。

证据目录：.artifacts/agent-system/<task>/regression-testing/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/test-generation.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





