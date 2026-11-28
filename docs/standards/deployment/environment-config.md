---
id: SPEC-ENVIRONMENT-CONFIG
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: devops_engineer
---

# 环境配置规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

开发/测试环境、配置优先级、密钥与工具路径。触发：启动、工具配置或环境故障。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：POM/npm/应用配置、脚本和本地环境。

输出：环境检查表、必要配置、脱敏样例与修复。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-ENVIRONMENT-CONFIG-01 | MUST | 版本以项目事实源和实际命令核验，记录PATH/JAVA_HOME等不同来源 | 有效执行路径与版本可查 |
| SPEC-ENVIRONMENT-CONFIG-02 | MUST | 每项配置定义名称、用途、类型、默认、必填、敏感性和环境差异 | 缺配置可定位 |
| SPEC-ENVIRONMENT-CONFIG-03 | MUST | 敏感值不写仓库/命令日志，样例使用不可用占位并说明来源 | 日志与样例无真实密钥 |
| SPEC-ENVIRONMENT-CONFIG-04 | MUST | 配置优先级和profile清楚，关键错误配置fail-fast | 缺失/错误/覆盖顺序测试 |
| SPEC-ENVIRONMENT-CONFIG-05 | MUST | 本地服务默认限制loopback，外部目标需明确授权范围 | 最终host/port与配置对应 |
| SPEC-ENVIRONMENT-CONFIG-06 | MUST | 工具检查安装、认证、网络和服务分别记录，不自动安装同类工具 | probe与真实任务结果区分 |
| SPEC-ENVIRONMENT-CONFIG-07 | MUST | 复用既有.mvn/settings-v2.xml和脚本路径，路径参数正确引用空格 | Windows实际执行成功 |
| SPEC-ENVIRONMENT-CONFIG-08 | MUST | 修改环境不覆盖用户全局设置，变更仅限任务授权位置 | 配置diff和恢复说明 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 采集脱敏环境与实际可执行文件
3. 定位配置优先级和失效来源，做最小局部修复
4. 用真实启动/命令验证并更新说明
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

当前PATH java损坏但JAVA_HOME可用需精确说明，不能仅查一个版本便判全环境健康。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

通过JAVA_HOME/bin/java.exe -version核实JDK25，用该路径启动；Maven使用settings-v2.xml，未打印密码。

### 异常或反例

把全局JAVA_HOME改到未知目录或将真实API Key写入application.yml。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：环境变量/版本/前提/敏感性可追踪，实际执行路径正确且关键配置负例可诊断。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/deployment/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





