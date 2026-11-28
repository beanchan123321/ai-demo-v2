---
id: SPEC-EXCEPTIONS-AND-LOGGING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# 异常和日志规范

规划对象：Backend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

错误分类、对外响应、应用日志和追踪。触发：异常处理或日志变更。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：接口错误表、敏感级别和观测需求。

输出：错误映射、脱敏日志、验证记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

无法复现错误时保留请求条件与原始脱敏证据，不凭日志文字猜成功。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

记录event=document_index_failed、traceId和不可识别租户引用，对外返回稳定错误码与重试说明；不写原文或Authorization。

### 异常或反例

log.error(完整请求头+提示词)并返回“成功”；异常消息直接包含数据库连接字符串。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：错误语义正确、可定位、无敏感泄漏与日志注入；所有异常分支有真实或明确mock证据。

证据目录：.artifacts/agent-system/<task>/exceptions-and-logging/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/backend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





