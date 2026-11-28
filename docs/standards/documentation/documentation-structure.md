---
id: SPEC-DOCUMENTATION-STRUCTURE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: tech_writer
---

# 文档结构规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

仓库文档分区、规范/流程/证据及Notion导航。触发：文档新增、迁移或结构调整。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有docs、agents、references与Notion项目中心。

输出：单一导航、文件归属和可追踪链接。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-STRUCTURE-01 | MUST | docs/standards按15领域管理，并补orchestration/acceptance责任区；规范59项可独立定位 | catalog与文件/角色映射一致 |
| SPEC-DOCUMENTATION-STRUCTURE-02 | MUST | Workflow放docs/workflows，Agent执行手册放agents/runbooks，命令放registry/references | 不建立重复冲突正文 |
| SPEC-DOCUMENTATION-STRUCTURE-03 | MUST | 原始运行产物统一.artifacts，长期文档引用报告路径和摘要 | 根目录无散落运行报告 |
| SPEC-DOCUMENTATION-STRUCTURE-04 | MUST | 仓库保存可执行规范与版本，Notion项目中心承担导航/决策同步，标双端版本 | 不再声称只有Notion有正文 |
| SPEC-DOCUMENTATION-STRUCTURE-05 | MUST | 复用官方ai-demo-v2项目和07 Agent体系，不另建项目主页 | Notion parent与返回URL核对 |
| SPEC-DOCUMENTATION-STRUCTURE-06 | MUST | 目录索引包含用途、责任人、状态和入口，新增文档回链 | 从根索引可达所有必需文件 |
| SPEC-DOCUMENTATION-STRUCTURE-07 | MUST | 历史文档保留并标替代关系，禁止无授权删除文件 | 历史来源与现行入口清楚 |
| SPEC-DOCUMENTATION-STRUCTURE-08 | MUST | 相对链接基于所在文件解析，外部/本地证据标明可用范围 | 本地链接检查无悬空 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点现有文档与正式来源，找重叠/断链
3. 按责任目录落文件并补索引和替代声明
4. 检查可达性、版本和Notion导航一致性
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

外部同步失败保留本地文件并标待同步，不创建第二个项目掩盖权限问题。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

docs/standards/README按12对象导航59项，catalog提供机器映射；Notion 07分区链接同一版本并如实标注同步状态。

### 异常或反例

规范正文只在聊天里，或者新建另一个ai-demo-v2主页导致多源冲突。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：规范、Workflow、手册、工具和报告均可导航，归属/状态/同步范围明确且本地链接有效。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/documentation/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





