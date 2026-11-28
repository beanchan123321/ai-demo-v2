---
id: SPEC-SONAR-RULES
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: code_reviewer
---

# Sonar 规则规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Sonar扫描范围、规则配置、结果与豁免管理。触发：Sonar接入、配置或问题处理。责任单元：code_reviewer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：sonar-project.properties、实际服务器/扫描器版本、质量决策。

输出：配置核对、扫描任务ID/结果与问题处置。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SONAR-RULES-01 | MUST | 先确认Scanner、服务器、认证与项目绑定，未运行不得报Sonar通过 | 版本及分析ID可查 |
| SPEC-SONAR-RULES-02 | MUST | 按模块路径扫描，sources/tests/binaries/coverage路径真实存在 | 配置与文件匹配 |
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

无Scanner/服务/认证标BLOCKED；本轮无实际Sonar分析，不能把本地lint称Sonar报告。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

交付记录包含分析ID、源码摘要、Quality Gate最终状态和覆盖XML路径；平台不可用时明确BLOCKED。

### 异常或反例

仅存在sonar-project.properties便报告Sonar合格，或分析尚未完成就判PASS。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：可从分析ID回到同源码、规则、覆盖和最终Gate；缺前提明确未验证。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/testing/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





