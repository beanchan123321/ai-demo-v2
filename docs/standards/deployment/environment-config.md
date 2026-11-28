---
id: SPEC-ENVIRONMENT-CONFIG
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 环境配置规范

规划对象：DevOps；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

开发/测试环境、配置优先级、密钥与工具路径。触发：启动、工具配置或环境故障。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：POM/npm/应用配置、脚本和本地环境。

输出：环境检查表、必要配置、脱敏样例与修复。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

当前PATH java损坏但JAVA_HOME可用需精确说明，不能仅查一个版本便判全环境健康。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

通过JAVA_HOME/bin/java.exe -version核实JDK25，用该路径启动；Maven使用settings-v2.xml，未打印密码。

### 异常或反例

把全局JAVA_HOME改到未知目录或将真实API Key写入application.yml。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、docker、prometheus、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：tool-probe、java-compile。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：环境变量/版本/前提/敏感性可追踪，实际执行路径正确且关键配置负例可诊断。

证据目录：.artifacts/agent-system/<task>/environment-config/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/deployment-verification.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/deployment/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





