---
id: SPEC-BACKUP-RESTORE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: devops_engineer
---

# 备份恢复规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

数据库、文件、配置和检索索引的备份与非生产恢复。触发：存储接入、发布准备或恢复演练。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据分类、依赖、容量和批准RPO/RTO。

输出：备份范围、加密/保留、恢复步骤和对账报告。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

没有数据服务/备份环境标BLOCKED；仅备份文件存在不能证明恢复能力。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

临时库恢复合成租户数据后比较行数、关键摘要、权限与检索重建结果，记录实际耗时。

### 异常或反例

备份命令退出0就称RPO/RTO达标，或直接覆盖生产库验证恢复。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：备份完整性与隔离恢复真实验证，数据/权限/关键功能对账通过，预算批准与未测范围清楚。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/deployment/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





