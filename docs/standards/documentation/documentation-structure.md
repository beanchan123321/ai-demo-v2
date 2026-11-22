---
id: SPEC-DOCUMENTATION-STRUCTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: tech_writer
---

# 文档结构规范

规划对象：Documentation；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

仓库文档分区、规范/流程/证据及ONES Wiki导航。触发：文档新增、迁移或结构调整。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有docs、agents、references与ONES Wiki项目中心。

输出：单一导航、文件归属和可追踪链接。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-STRUCTURE-01 | MUST | docs/standards按15领域管理，并补orchestration/acceptance责任区；规范59项可独立定位 | catalog与文件/角色映射一致 |
| SPEC-DOCUMENTATION-STRUCTURE-02 | MUST | Workflow放docs/workflows，Agent执行手册放agents/runbooks，命令放registry/references | 不建立重复冲突正文 |
| SPEC-DOCUMENTATION-STRUCTURE-03 | MUST | 原始运行产物统一.artifacts，长期文档引用报告路径和摘要 | 根目录无散落运行报告 |
| SPEC-DOCUMENTATION-STRUCTURE-04 | MUST | 仓库保存可执行规范与版本，ONES Wiki项目中心承担导航/决策同步，标双端版本 | 不再声称只有ONES Wiki有正文 |
| SPEC-DOCUMENTATION-STRUCTURE-05 | MUST | 复用官方ai-demo-v2项目和07 Agent体系，不另建项目主页 | ONES Wiki parent与返回URL核对 |
| SPEC-DOCUMENTATION-STRUCTURE-06 | MUST | 目录索引包含用途、责任人、状态和入口，新增文档回链 | 从根索引可达所有必需文件 |
| SPEC-DOCUMENTATION-STRUCTURE-07 | MUST | 历史文档保留并标替代关系，禁止无授权删除文件 | 历史来源与现行入口清楚 |
| SPEC-DOCUMENTATION-STRUCTURE-08 | MUST | 相对链接基于所在文件解析，外部/本地证据标明可用范围 | 本地链接检查无悬空 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点现有文档与正式来源，找重叠/断链
3. 按责任目录落文件并补索引和替代声明
4. 检查可达性、版本和ONES Wiki导航一致性
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

外部同步失败保留本地文件并标待同步，不创建第二个项目掩盖权限问题。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

docs/standards/README按12对象导航59项，catalog提供机器映射；ONES Wiki 07分区链接同一版本并如实标注同步状态。

### 异常或反例

规范正文只在聊天里，或者新建另一个ai-demo-v2主页导致多源冲突。

## 8. 验证、工具和交付验收

适用工具：repository、ones、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：规范、Workflow、手册、工具和报告均可导航，归属/状态/同步范围明确且本地链接有效。

证据目录：.artifacts/agent-system/<task>/documentation-structure/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/documentation-sync.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/documentation/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





