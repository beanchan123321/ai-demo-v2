---
id: SPEC-QUALITY-GATES
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: code_reviewer
---

# 质量门禁规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

构建、lint、覆盖、SBOM、安全与交付状态聚合。触发：验证、CI或交付前自检。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：正式质量决策、注册命令、源码与依赖锁定文件。

输出：逐门禁报告、原始日志、覆盖与未执行清单。

双轨口径：JaCoCo 1% 仅为存量防回归下限；本次任务新增/修改的核心业务逻辑必须补齐正常、边界、异常三类单测并计入 Surefire 发现数，不得以 1% 空门槛宣称通过。

双轨口径：JaCoCo 1% 仅为存量防回归下限；本次任务新增/修改的核心业务逻辑必须补齐正常、边界、异常三类单测并计入 Surefire 发现数，不得以 1% 空门槛宣称通过。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-QUALITY-GATES-01 | MUST | 以docs/quality/DECISIONS为正式口径，新增阈值先评审 | 不改1%覆盖/现有lint设置 |
| SPEC-QUALITY-GATES-02 | MUST | java-verify要求Surefire发现数、JaCoCo检查和SBOM产物，compile不替代 | 退出码及实际报告核对 |
| SPEC-QUALITY-GATES-03 | MUST | lint-js零警告；lint-css记录匹配数量，空输入仅命令通过 | 全量与局部结果不混用 |
| SPEC-QUALITY-GATES-04 | MUST | Snyk依赖PR/high与Trivy镜像critical/high ignore-unfixed分工保持 | 不重复设两个依赖PR门禁 |
| SPEC-QUALITY-GATES-05 | MUST | 工具缺失、跳过、超时、零测试与FAIL区分，必需未执行不能总PASS | 结果聚合包含not_run |
| SPEC-QUALITY-GATES-06 | MUST | 命令证据记录参数、环境、输入/输出摘要、耗时和日志 | 输入变化后证据失效 |
| SPEC-QUALITY-GATES-07 | MUST | 子集命令通过只能PARTIAL，全部命令通过仍待AC独立验收 | run_status与task_status分开 |
| SPEC-QUALITY-GATES-08 | MUST | 修复后重跑受影响检查，保留原失败，不反复无依据扩大测试 | 复跑原因和覆盖可追踪 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 从任务风险确定必需门禁与适用性
3. probe后运行固定命令并收集实际报告
4. 核对发现数、输入摘要和全部AC，形成含限制的结论
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

失败定位实现/测试/工具/环境；无权限修改处提供补丁，保持门禁FAIL或BLOCKED。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

java-verify通过且1个测试，CSS空输入命令通过，ESLint全量失败；总体不得写“全部质量通过”。

### 异常或反例

忽略退出非0或缺工具直接标绿，或只列Playwright用例就称UI通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：每个必需门禁均有有效证据，状态聚合无漏项，阈值和正式口径未被暗改。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





