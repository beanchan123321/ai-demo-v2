---
topic: ADV-152 全量质量链实弹练兵
date: 2026-11-29
type: 工具链/流程
---

# ADV-152 全量质量链实弹练兵（2026-11-29）

## 现状

主控带队完整跑通质量链+测试链：Sonar 15 语言 profile 最高化并关联项目；存量 51 条问题（3 BLOCKER/7 CRITICAL/34 MAJOR/7 MINOR）分 A/B 修复单元清零（commit 6134963）；kodus 全量评审 23 文件 0 问题；ocr 两轮 AI 评审 20 findings 全部修复（二轮 commit 2b32c14）；全仓 mvn verify 13 模块绿、GW-SEC 与 secrets 扫描通过；覆盖率基线实测全仓 33.2%（分支 26.0%）。

## 根因与坑

1. **Sonar 复扫卡点**：SonarCloud 项目仍开 Automatic Analysis，手动上传报 conflict；`set_automatic_analysis` 在 editions/projects/alm_settings 三个 API 前缀均 404——该开关只能网页端关闭（Project Settings → General），token 无法代办。
2. **网关 429/断流**：ocr 默认并发 8 撞本机网关 user concurrency limit，`--concurrency 2` 解决；子代理跨网关跑长任务 504/EOF 断流率高（OCR 修复任务 5 连派 4 断），第 5 次成功——断流重派是有效策略而非浪费。
3. **SQL 注入修复模式**：多服务重复的标识符白名单收敛为单一 `SqlIdentifier.validate/validateOrThrow`（宽松并集+64 上限），拼接点统一走它；NOSONAR 只用于业务上必须动态拼接且已有多层校验收口的点。
4. **子代理收尾纪律**：delegate 时写域限定+要求 detect-changes 报告+不 commit，主控统一 secrets 扫描后收口；5 文件改动 detect-changes low/0 affected 即放行，CRITICAL 必须逐条人工确认。

## 结论

- 质量链各环节真实跑通并留证据：`.artifacts/agent-system/adv152/run1/`（ocr/kodus 评审 JSON）、`.tmp/sonar-baseline.json`（51 条基线）、coverage-gap.md（33.2%→90% 分批路线：monitor-service 10.6% → data-warehouse 23.1% → common 26.2%，JaCoCo 下限 1%→30%→60%→90% 渐进上调）。
- 90% 覆盖率无法单会话冲到：testgen 大类生成撞网关断流 2 次，且 AI 产物只进 out/ 暂存、人工批准才入 src/test（红线），补测必须按模块分批人工审核推进。
- Sonar 复扫消警对比待 Automatic Analysis 关闭后跑 `scripts/sonar-scan.ps1` 补做，否则 Sonar 界面仍显示修复前 51 条旧快照。

## 复用条件

- 需要跑全链质量门禁或向 SonarCloud 上传分析时（先确认网页端开关状态）。
- 复用 SqlIdentifier 集中校验模式新增 SQL 拼接点时。
- 子代理跨网关长任务断流后重派、ocr 评审并发参数选择时。
