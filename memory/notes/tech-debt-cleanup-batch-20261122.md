# 技术债务清理批次方法论（ADV-116~119）

- 日期：2026-11-22 · 记录人：main_orchestrator · 来源：Bean 会话指令（清理现有模块的技术债务）

## 现状

ADV-116~119 闭环完成：admin-api 遗留端点 POST /api/admin/user/vo 下线（含契约测试）、start-gateway.bat 改 v2 相对路径+1.0-SNAPSHOT、monitor_rule 判清理并产出 DROP 脚本（未执行）、技术文档 6 处债务状态标注、changelog 新建、Notion 2 页同步。代码随 797c06f、文档随 111e72b 入库推送 origin/main。

## 根因

v1→v2 迁移未做债务清单收口，遗留沉淀在三处：代码（无调用方端点）、脚本（v1 硬编码路径）、数据（无主表）。技术文档的缺口/债务表是有效的债务发现面，可直接作为清理任务的需求源。

## 结论

- 清理流程可复刻：文档定位债务 → 引用面核查（rg 全仓+v1 只读仓溯源）→ 单点清理+回归验证 → 三方（文档/Notion/台账）状态标注闭环。
- monitor_rule 式遗留表判定靠 v1 只读仓找历史归属模块；「零业务引用+无种子数据+源模块未迁移」三条齐备才判 DROP。
- Jira 工具坑：transitionJiraIssue 用 transitionId 字符串；addOrEditJiraIssueComment 参数是 commentBody（不是 body）；无 listTransitions 直连工具时用 executeRead({name:"listJiraIssueTransitions"})。
- 并行收口线程会批量提交工作区改动：先 git log -- <file> 判断文件是否已被扫走，主控只补提交自己批次的增量（git add/commit 用 -- 分隔精确文件清单）。
- CRLF 环境下 apply_patch 行匹配易失配，按行号精确定位重试。

## 复用条件

后续清理类/收口类任务；跨单元（后端+数据+文档）闭环时按本批单据结构复刻：单元 Epic 下建任務→進行中→完成，证据评论回写。

