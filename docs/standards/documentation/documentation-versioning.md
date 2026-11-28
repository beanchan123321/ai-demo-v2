---
id: SPEC-DOCUMENTATION-VERSIONING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: tech_writer
---

# 文档版本规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

文档/规范版本、批准和替代关系。触发：条款变化、审批、废弃或同步。责任单元：tech_writer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现行版本、变更需求、影响和批准来源。

输出：版本元数据、变更记录及迁移说明。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCUMENTATION-VERSIONING-01 | MUST | 规范具id/version/status/owner，目录元数据与正文一致 | 自动核对frontmatter和catalog |
| SPEC-DOCUMENTATION-VERSIONING-02 | MUST | 生命周期DRAFT→REVIEW→APPROVED→DEPRECATED，内容完成与批准分开 | 无批准不能APPROVED |
| SPEC-DOCUMENTATION-VERSIONING-03 | MUST | 批准含人、日期、来源、范围，不允许Agent编造审批 | 审批来源可追踪 |
| SPEC-DOCUMENTATION-VERSIONING-04 | MUST | 破坏义务/阈值变化升主版本，兼容扩展次版本，澄清修订补丁 | 变更说明匹配影响 |
| SPEC-DOCUMENTATION-VERSIONING-05 | MUST | 记录修改理由、条款ID、影响任务和验证，不只写“更新” | 版本差异可审阅 |
| SPEC-DOCUMENTATION-VERSIONING-06 | MUST | 任务包固定规范版本与状态，过期引用需重新评估 | 验证器拒绝stale standard |
| SPEC-DOCUMENTATION-VERSIONING-07 | MUST | 废弃说明替代版本、迁移期限和旧任务处理，不直接删正文 | 历史链接仍可解释 |
| SPEC-DOCUMENTATION-VERSIONING-08 | MUST | 仓库/Notion同时标版本与同步状态，失败不得声称一致 | 远端返回与本地摘要比对 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 评估条款兼容与正式状态
3. 更新正文/目录/引用和变更说明，提交相应审批
4. 校验所有引用与双端版本，记录未同步项
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

未批准保持REVIEW，不能因用户要求细化就自行授予正式规范批准。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

1.0.0 REVIEW content_status=COMPLETE表示细则完整待审；approval为空且不覆盖现有正式门禁。

### 异常或反例

生成文件后自动approved_by=Bean，或只改README状态而catalog仍DRAFT。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：所有版本/状态/引用一致，审批可追踪，任务包无失效规范且历史可还原。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/documentation/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





