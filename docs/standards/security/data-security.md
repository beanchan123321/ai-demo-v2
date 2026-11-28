---
id: SPEC-DATA-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: security_engineer
---

# 数据安全规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

敏感数据全生命周期、检索和审计保护。触发：数据采集、存储、传输、导出或AI处理。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据字典、分类、用途、保留与授权。

输出：分类清单、最小化/脱敏/保留和验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

重要数据删除及生产改动始终用户操作；不能为清理测试随意删除业务数据。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

测试使用虚构文档与租户，报告只保留摘要和匿名ID；撤权后缓存及向量引用都不能继续返回原文。

### 异常或反例

把完整知识库、Authorization和模型提示词上传到扫描器或写入交付报告。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：数据副本、权限、外传、脱敏、保留和恢复边界完整，敏感信息不出现在测试证据。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/security/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





