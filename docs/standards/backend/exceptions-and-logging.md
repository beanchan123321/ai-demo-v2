---
id: SPEC-EXCEPTIONS-AND-LOGGING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: java_developer
---

# 异常和日志规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

错误分类、对外响应、应用日志和追踪。触发：异常处理或日志变更。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：接口错误表、敏感级别和观测需求。

输出：错误映射、脱敏日志、验证记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-EXCEPTIONS-AND-LOGGING-01 | MUST | 区分参数、认证、授权、冲突、外部故障与内部错误并映射契约 | 每类错误有码和HTTP状态 |
| SPEC-EXCEPTIONS-AND-LOGGING-02 | MUST | 全局异常处理保留服务端原因，对外隐藏堆栈/SQL/内部路径 | 响应与日志分别断言 |
| SPEC-EXCEPTIONS-AND-LOGGING-03 | MUST | 日志使用参数化输出，必要字段含任务/请求关联ID和事件结果 | 一次请求可串联诊断 |
| SPEC-EXCEPTIONS-AND-LOGGING-04 | MUST | 禁止记录密码、Token、密钥、完整文档/提示词及敏感个人信息 | 日志样本脱敏检查 |
| SPEC-EXCEPTIONS-AND-LOGGING-05 | MUST | 级别按可操作性区分，避免每层重复堆栈和高频成功ERROR | 单故障日志无重复洪泛 |
| SPEC-EXCEPTIONS-AND-LOGGING-06 | MUST | 消息外部输入移除控制字符，结构化字段避免日志注入 | CRLF/超长输入测试 |
| SPEC-EXCEPTIONS-AND-LOGGING-07 | MUST | 保留cause且记录可诊断上下文，不能catch后伪装成功 | 客户端失败与服务端记录一致 |
| SPEC-EXCEPTIONS-AND-LOGGING-08 | MUST | 日志保留周期、访问权限和采样有环境配置，审计事件不可随意采样丢失 | 配置与审计查询说明 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 列异常来源与外部错误映射
3. 在可信边界记录一次必要原因与关联ID
4. 测试错误响应、日志脱敏/注入及重复记录
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无法复现错误时保留请求条件与原始脱敏证据，不凭日志文字猜成功。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

记录event=document_index_failed、traceId和不可识别租户引用，对外返回稳定错误码与重试说明；不写原文或Authorization。

### 异常或反例

log.error(完整请求头+提示词)并返回“成功”；异常消息直接包含数据库连接字符串。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：错误语义正确、可定位、无敏感泄漏与日志注入；所有异常分支有真实或明确mock证据。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/backend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





