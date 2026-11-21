# 多模块微服务化迁移经验（ADV-13 / ADV-15）

最近更新：2026-11-21

一句话摘要：v1 admin 四件套与公共代码迁入 v2 多模块结构（迁移提交 6e67938，346 文件），Jira 以 Epic ADV-15 归口、按模块拆 5 个任务（ADV-17~21）并全部回写完成；8 个本地提交尚未推送。

## 核心结论

- 迁移批次：本地提交 6e67938（迁移，346 文件）；规范吸收批次 cc25f20 / 3c26b4e / f54566a（docs/agents/jira-sync-batch/context.md 证据段）。
- 模块结构：根 POM 为 pom 聚合，模块为 common、api/{admin-api,admin-auth,admin-log}、gateway/admin-gateway；服务启动类在各自模块内，Sonar 按模块路径扫描（pom.xml 聚合注释、AGENTS.md 技术栈基线表）。
- Jira 口径：Epic ADV-15「V2 微服务化改造：v1 后端代码迁移」，子任务 ADV-17 common / ADV-18 admin-api / ADV-19 admin-auth / ADV-20 admin-log / ADV-21 admin-gateway，含文件规模/包结构/测试明细描述，全部完成并经 JQL 复核（docs/agents/jira-sync-batch/context.md 远端变更记录）。
- ADV-13 保留为历史单，描述改写为拆分归档说明并挂到 ADV-15 下，避免与新口径冲突（docs/agents/jira-sync-batch/context.md）。
- 8 个未推送提交待授权 push（docs/agents/jira-sync-batch/context.md 未完成/待办段）。

## 关键决定

- 迁移类建 Epic 归口、按模块拆任务；统筹类建 Epic 归口、不散落为独立任务：用户 2026-11-21 口径（docs/agents/jira-sync-batch/context.md 关键决定段）。
- 完成即回写：ADV-17~21 回写完成，ADV-15 在五个子任务全部完成后回写完成，ADV-13 状态回写完成；完成时在描述或评论留 commit、文件规模等证据（docs/agents/jira-sync-batch/context.md、docs/agents/jira-sync/RULES.md 时点与证据段）。
- 第二批补挂载：ADV-12 / ADV-14 / ADV-23 挂 ADV-16，ADV-13 挂 ADV-15，ADV-3~11 历史单按用户口径保留在 ADV-2 下，JQL 复核后无游离任务（docs/agents/jira-sync-batch/context.md 第二批）。

## 易错点

- 中文注释源码必须显式声明 UTF-8（project.build.sourceEncoding）：Windows 缺省走 GBK，多字节字符被误解码后出现"需要 class/interface/enum/record"类诡异编译错误，且同一份代码在不同机器表现不一致（pom.xml 编码属性注释）。
- Java 25 工具链版本约束：JaCoCo 需 0.8.13 起（支持类文件 major 69，当前 0.8.13）；ArchUnit 需 1.4.1 起（当前 1.5.1）；升级 JDK 时先核这两处版本（pom.xml 测试与质量门禁属性注释）。
- 覆盖率门禁策略：jacoco line/instruction 下限先设 0.01（1%）挡倒退，再随模块落地逐季度抬升；无测试的模块自动跳过（pom.xml jacoco 配置、AGENTS.md 质量门禁段）。
- CycloneDX SBOM 绑定 package 阶段产出 target/bom.json，避免"插件声明了但从不生成 bom.json"；离线构建自动跳过（pom.xml cyclonedx 注释）。
- 迁移完成不等于收尾完成：Jira 状态未回写视为交接未完成（docs/agents/jira-sync/RULES.md）；push 需单独授权（AGENTS.md Git 授权段）。

## 相关文件

- [docs/agents/jira-sync-batch/context.md](../../agents/jira-sync-batch/context.md)
- [docs/agents/jira-sync/RULES.md](../../agents/jira-sync/RULES.md)
- [AGENTS.md](../../../AGENTS.md)
- [pom.xml](../../../pom.xml)

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
