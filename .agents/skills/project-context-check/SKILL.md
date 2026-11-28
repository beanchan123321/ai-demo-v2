---
name: project-context-check
description: 在接收任务或发现上下文变化时，读取真实项目、现有规范与授权，形成最小共享上下文和输入摘要；适用于全部 Agent。
---

# 项目上下文检查

1. 读取 AGENTS.md、agents/CONTRACT.md 与自己的 agents/runbooks 手册。接包时同步核对本任务的ADV工单：有父单挂父单、无则按SPEC-TASK-MANAGEMENT-10建单（大型工作+具体任務+显式受托人），开工流转「进行中」；Jira / Notion不可用记LOCAL号与同步待办。用 git status --short 和 git diff --stat 检查已有改动；用 rg --files 与 rg -n 定位本任务代码、配置、测试和历史，不全盘扫描无关目录。
2. 按任务读取 pom.xml 或 package.json/lock、适用正式质量决定、docs/standards/catalog.json/index.json。核 ID、版本、APPROVED、批准来源与 SHA256；参考批准记录 docs/agents/approvals/ADV-12-approved.json。
3. 在任务自身获准的报告写域记录 goal、AC、相关路径、摘要、前置任务、写者、目标环境、未决点与本轮适用验证。文件摘要示例：Get-FileHash -Algorithm SHA256 -LiteralPath agents/registry.json。凭据只记存在性。
4. 只检查马上需要的工具，方法见 agents/tools/MANUAL.md。设计文档任务运行 py -3 .agent/tools/verify_agents.py；没有业务实现改动时不启动服务、Maven、UI、扫描或部署。
5. 输入或目标变化时重核受影响证据；缺必需上下文为 BLOCKED，矛盾待复核为 NEEDS_REVIEW。给出真实缺项与可继续范围，不能把历史清单当已安装或当前行为。

交付：docs/agents/<task>/context.md 与授权证据目录的输入摘要；路径须在任务 write/artifact_write 内。无写权先向主控报告所需具体文件，不直接改其他角色目录。
