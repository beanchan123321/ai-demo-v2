---
id: SPEC-REGRESSION-TESTING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ai_test_engineer
---

# 回归测试规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

修复后风险回归与缺陷复测范围。触发：缺陷修复、共享组件或依赖变化。责任单元：ai_test_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：原缺陷、diff、调用者、历史用例和基线。

输出：回归矩阵、执行结果和未覆盖风险。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

不能复现记录条件差异；发现新问题建独立缺陷，不能删测试缩范围。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

健康401/404误判修复后，不仅测200，还测DOWN、坏JSON、媒体类型和重定向，要求真实Playwright退出非0。

### 异常或反例

只用成功响应测一次，删掉持续失败的负例后报告回归通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：原缺陷及相邻风险均有结果，首次失败/修复/复测和未覆盖可追踪。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





