---
id: SPEC-QUALITY-GATES
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: code_reviewer
---

# 质量门禁规范

规划对象：Code Quality；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

构建、lint、覆盖、SBOM、安全与交付状态聚合。触发：验证、CI或交付前自检。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：正式质量决策、注册命令、源码与依赖锁定文件。

输出：逐门禁报告、原始日志、覆盖与未执行清单。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

失败定位实现/测试/工具/环境；无权限修改处提供补丁，保持门禁FAIL或BLOCKED。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

java-verify通过且1个测试，CSS空输入命令通过，ESLint全量失败；总体不得写“全部质量通过”。

### 异常或反例

忽略退出非0或缺工具直接标绿，或只列Playwright用例就称UI通过。

## 8. 验证、工具和交付验收

适用工具：repository、eslint、stylelint、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify、lint-js、lint-css、system-tests、system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：每个必需门禁均有有效证据，状态聚合无漏项，阈值和正式口径未被暗改。

证据目录：.artifacts/agent-system/<task>/quality-gates/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/quality-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





