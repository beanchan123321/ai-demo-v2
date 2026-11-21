# 任务上下文：ADV-34 执行资产模板迁移评估（v1 templates 12 份）

- goal：逐份评估 v1 docs/templates 12 份执行资产的迁移价值，形成迁移候选包供 Bean 批准后落 docs/templates；本轮不实际写入 docs/templates。
- Jira：ADV-34（挂 Epic ADV-27「V1 文档全面吸收（第二轮）」）。
- execution_mode：STANDARD；写域：docs/agents/v1-docs-absorption-round2/adv-34/。
- 执行者变更说明：原派发子代理 /root/adv34_templates 运行约 80 分钟无产出（stale host），经主控中断后由 /root 主控直接接手完成；Bean 已确认该子代理卡死。

## AC

1. 12 份模板逐份判定（直接搬入 / 本地化改写 / 不迁移）并给理由；
2. 建议迁移模板附本地化要点清单（规范引用换 v2 条款、剥离环境绑定、结构适配）；
3. 采纳 ADV-31 威胁建模模板迁移建议并核对（写入 disposition.md）；
4. 本轮不写 docs/templates/，不修改 APPROVED 规范，不做 git 写操作；
5. py -3 .agents/tools/verify_agents.py 结果如实记录。

## 输入摘要

- v1 源：C:\Users\Administrator\IdeaProjects4\ai-demo\docs\templates\ 12 份（1.2~3.7KB/份），2026-11-21 全文读取完毕；
- 交叉输入：docs/agents/v1-docs-absorption-round2/adv-31/disposition.md 模板评估节；
- 既有判定基线：docs/agents/v1-docs-absorption/README.md 第 2 节（templates 判定「不迁移正文，可经批准后搬入 docs/templates」）。

## 新发现（超出本单范围，登记待办）

模板引用链暴露 3 个分区共 10 份文件未在前两轮覆盖判定中：08-devops 其余 3 份（CI_CD、DEPLOYMENT、DOCKER_K8S，第一轮仅吸收 MONITORING/INCIDENT 进 SC-004）、15-domain-engineering 3 份（BUSINESS_ANALYSIS、DOMAIN_MODELING、RBAC_AND_DATA_PERMISSION，完全未覆盖）、17-delivery-and-enablement 其余 2 份（FIELD_DELIVERY_AND_PRIVATE_DEPLOY、TECHNICAL_WRITING_AND_API_DOCS，SECOPS 已由 ADV-31 处理）。建议主控补建 Jira 任务归口（见 disposition.md 第 5 节）。

## 自测记录

py -3 .agents/tools/verify_agents.py 最终运行（三份交付落盘后）：退出码 1，1614 项检查、10 项失败。失败项全部为他人进行中改动的批准内容校验：.agents/tools/validate_design.py、docs/standards/README.md、docs/standards/catalog.json、docs/standards/index.json、docs/standards/orchestration/STANDARD.md、docs/standards/orchestration/task-management.md、SPEC-TASK-MANAGEMENT 批准摘要、STD-ORCHESTRATION 元数据与摘要、current design task packet（stale standard: STD-ORCHESTRATION）。失败清单不含 adv-34 任何路径，本单 3 份新文件链接校验全部通过；并行批次期间基线在 1583~1607 PASS 与当前 1614/10 FAIL 间波动，系他人未提交改动持续演进所致，与本单无关。

## 未决点

1. 迁移候选包的批准与落地排期由 Bean 决定；UX_DESIGN_REVIEW 的迁移价值判定（迁移 vs 不迁移）建议 Bean 拍板；
2. 10 份未覆盖文件的补判任务待建单。
