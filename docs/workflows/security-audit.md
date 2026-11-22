# 安全检查 Workflow

状态 APPROVED；版本 1.0.0；批准记录 [ADV-12](../agents/approvals/ADV-12-approved.json)。机器定义 [security-audit.json](security-audit.json)。

## 触发条件

新攻击面/认证权限/依赖/上传/AI工具或安全风险。

## 输入与前置

授权目标/账户/负载范围、数据流、代码/依赖/镜像和安全要求。先读 AGENTS.md、agents/CONTRACT.md、适用手册和规范；固定任务包、输入摘要与具体写域。

## 执行步骤

1. 核目标与数据使用授权，画信任边界及AI/RAG/工具权限。
2. 按攻击面选认证/动作/对象/租户、注入/上传/SSRF/外传等适用用例。
3. 工具安装/规则/许可就绪后执行Gitleaks/Semgrep、PR依赖Snyk、镜像Trivy，职责分开。
4. 去重/判误报/P0-P3定级，报告脱敏重现与覆盖缺口。
5. owner修复后复测原载荷和变体，统一审例外/规范修订。

每步记录真实输入、输出文件和证据路径；下游开始前核前置输出和摘要。同目录串行，独立目录且当前会话允许委派才可并行。

## 参与单元与依赖

Security主审；Backend/Frontend/DevOps各自修复；AI Test/Acceptance复验。

授权/威胁面→工具/数据→检查→分诊→修复→复测。作者完成自测，最终独立复核由未参与该产物实现者执行；主控核实际文件、退出码与原始报告。

## 使用工具和调用

repository、Gitleaks、Semgrep、Snyk、Trivy、maven、agent-system；本地缺工具需先补前提。详见 [共享工具手册](../../agents/tools/MANUAL.md)。注册命令候选：tool-probe、system-verify、design-verify；按任务选择。

Agent设计/配置/文档修改只运行 py -3 .agents/tools/verify_agents.py；无业务变更不启动Maven、服务、UI、扫描或部署。其它命令的输入、参数和失败语义由工具注册表限定。工具只在使用前按需检查，不因Workflow提到全部能力就全量探测。

## 输出文件

docs/security/<task>/{threat-model,findings,retest}.md及脱敏原始报告。具体路径先列入scope.write与artifact_write，命令运行副作用另列；不能写入另一个角色的核心文件。

## 验收条件

必需高危发现已闭环或真实批准例外，扫描覆盖/目标/库时间明确。所有结论逐AC对应当前证据；NOT_RUN或缺工具不能当PASS。设计生效与角色真实业务能力分别判断。

## 失败与恢复

工具缺失和认证失败不写0漏洞；动态安全测试无授权不执行。保留首次输出，区分实现、用例、工具和环境；最小修复后同条件复验，禁止降门槛、删断言、伪造审批或报告。

## 权限与版本

Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。 生产/数据破坏操作须单独授权。本文件本次已批准；后续实质变更按规范生命周期提交新版本。


