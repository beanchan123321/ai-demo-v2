---
id: SPEC-BACKUP-RESTORE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 备份恢复规范

规划对象：DevOps；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

数据库、文件、配置和检索索引的备份与非生产恢复。触发：存储接入、发布准备或恢复演练。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据分类、依赖、容量和批准RPO/RTO。

输出：备份范围、加密/保留、恢复步骤和对账报告。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-BACKUP-RESTORE-01 | MUST | 定义数据源、副本、依赖与一致性时间点，索引可重建性需验证 | 所有关键数据有备份/重建归属 |
| SPEC-BACKUP-RESTORE-02 | MUST | RPO/RTO由业务批准，示例数字不直接成为生产承诺 | 有批准来源和测量定义 |
| SPEC-BACKUP-RESTORE-03 | MUST | 备份加密、访问最小化、密钥独立且可恢复 | 权限和解密前提检查 |
| SPEC-BACKUP-RESTORE-04 | MUST | 计划包含全量/增量、校验、保留、异地和失败告警 | 备份成功需校验产物可读 |
| SPEC-BACKUP-RESTORE-05 | MUST | 恢复在隔离非生产目标，不覆盖生产或原始重要数据 | 目标环境及授权核对 |
| SPEC-BACKUP-RESTORE-06 | MUST | 恢复顺序考虑MySQL/文件/缓存/索引/消息一致性，避免回放重复副作用 | 对账与幂等检查 |
| SPEC-BACKUP-RESTORE-07 | MUST | 恢复验收核对行数/摘要/约束/权限/关键API及实际耗时 | 记录实际恢复点和耗时 |
| SPEC-BACKUP-RESTORE-08 | MUST | 删除过期备份/生产恢复由用户执行，方案明确不可逆风险 | 无自动破坏动作 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点关键数据与可重建副本，确认目标和预算
3. 制作并校验授权测试备份，在隔离环境恢复
4. 对账数据和权限，测量恢复指标并评审差距
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

没有数据服务/备份环境标BLOCKED；仅备份文件存在不能证明恢复能力。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

临时库恢复合成租户数据后比较行数、关键摘要、权限与检索重建结果，记录实际耗时。

### 异常或反例

备份命令退出0就称RPO/RTO达标，或直接覆盖生产库验证恢复。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、docker、prometheus、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：备份完整性与隔离恢复真实验证，数据/权限/关键功能对账通过，预算批准与未测范围清楚。

证据目录：.artifacts/agent-system/<task>/backup-restore/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/deployment-verification.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/deployment/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





