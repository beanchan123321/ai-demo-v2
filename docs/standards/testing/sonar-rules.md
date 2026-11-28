---
id: SPEC-SONAR-RULES
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: code_reviewer
---

# Sonar 规则规范

规划对象：Code Quality；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Sonar扫描范围、规则配置、结果与豁免管理。触发：Sonar接入、配置或问题处理。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：sonar-project.properties、实际服务器/扫描器版本、质量决策。

输出：配置核对、扫描任务ID/结果与问题处置。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SONAR-RULES-01 | MUST | 先确认Scanner、服务器、认证与项目绑定，未运行不得报Sonar通过 | 版本及分析ID可查 |
| SPEC-SONAR-RULES-02 | MUST | 根单模块按根目录扫描，sources/tests/binaries/coverage路径真实存在 | 配置与文件匹配 |
| SPEC-SONAR-RULES-03 | MUST | 规则集与Quality Gate来自实际平台导出，不编造默认阈值 | 记录profile/gate名称和版本 |
| SPEC-SONAR-RULES-04 | MUST | 新代码与全量债务分别统计，注明比较分支/日期和源码摘要 | 报告定位到同一版本 |
| SPEC-SONAR-RULES-05 | MUST | JaCoCo导入真实XML，缺报告与覆盖率0分开诊断 | 实际扫描日志导入成功 |
| SPEC-SONAR-RULES-06 | MUST | Token由环境或密钥注入，不打印参数值，不存仓库 | 日志与配置脱敏 |
| SPEC-SONAR-RULES-07 | MUST | 排除与豁免有业务理由、影响、期限和批准，禁整包躲扫描 | 配置差异和审批核对 |
| SPEC-SONAR-RULES-08 | MUST | 结果需等平台后台任务完成，上传成功不等于Gate通过 | 后台任务和Gate最终状态 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 检查配置、认证和产物前提
3. 在授权平台运行扫描并保存分析ID/脱敏日志
4. 查询最终后台结果并逐项对齐问题和批准门禁
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无Scanner/服务/认证标BLOCKED；本轮无实际Sonar分析，不能把本地lint称Sonar报告。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

交付记录包含分析ID、源码摘要、Quality Gate最终状态和覆盖XML路径；平台不可用时明确BLOCKED。

### 异常或反例

仅存在sonar-project.properties便报告Sonar合格，或分析尚未完成就判PASS。

## 8. 验证、工具和交付验收

适用工具：repository、eslint、stylelint、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：可从分析ID回到同源码、规则、覆盖和最终Gate；缺前提明确未验证。

证据目录：.artifacts/agent-system/<task>/sonar-rules/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/quality-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/testing/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





