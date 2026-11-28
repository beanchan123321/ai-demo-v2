---
id: SPEC-DATA-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 数据安全规范

规划对象：Security；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

敏感数据全生命周期、检索和审计保护。触发：数据采集、存储、传输、导出或AI处理。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据字典、分类、用途、保留与授权。

输出：分类清单、最小化/脱敏/保留和验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-SECURITY-01 | MUST | 字段按公开/内部/敏感分级，注明用途、拥有者和保留 | 分类覆盖文件、向量、缓存和日志 |
| SPEC-DATA-SECURITY-02 | MUST | 只采集任务必需数据，测试用合成/脱敏样本 | 无生产原文或个人数据复制 |
| SPEC-DATA-SECURITY-03 | MUST | 传输与静态加密按已批准环境方案，密钥分离轮换 | 配置与实际连接证据，未启用不冒充 |
| SPEC-DATA-SECURITY-04 | MUST | 日志、报告和导出默认脱敏，下载按用户/对象授权 | 导出URL/日志抽样无泄漏 |
| SPEC-DATA-SECURITY-05 | MUST | 删除/归档/撤销覆盖MySQL、缓存、ES、Milvus及备份策略 | 数据副本和失效传播清单 |
| SPEC-DATA-SECURITY-06 | MUST | AI服务发送数据前确认范围和服务设置，不默认允许外传知识原文 | 请求样本及用户批准/配置依据 |
| SPEC-DATA-SECURITY-07 | MUST | 检索和缓存隔离租户与权限，向量结果必须再核对可访问性 | 跨租户/撤权后检索负例 |
| SPEC-DATA-SECURITY-08 | MUST | 备份、审计和故障证据同样受访问控制与保留限制 | 恢复/读取审计与权限检查 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 按数据流盘点副本和敏感字段
3. 定义每环节授权、最小化、脱敏和到期处理
4. 验证导出/检索/日志/撤权以及非生产恢复
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

重要数据删除及生产改动始终用户操作；不能为清理测试随意删除业务数据。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

测试使用虚构文档与租户，报告只保留摘要和匿名ID；撤权后缓存及向量引用都不能继续返回原文。

### 异常或反例

把完整知识库、Authorization和模型提示词上传到扫描器或写入交付报告。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：数据副本、权限、外传、脱敏、保留和恢复边界完整，敏感信息不出现在测试证据。

证据目录：.artifacts/agent-system/<task>/data-security/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/security-audit.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/security/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





