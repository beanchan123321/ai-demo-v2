---
topic: ADV-152 Sonar 全量修复批次2（187 文件）
date: 2026-11-29
type: 质量门禁/流程
---

# ADV-152 Sonar 全量修复批次2（2026-11-29）

## 现状

批次2 落盘 commit aa4c62c（187 文件，+9029/-3479）+ 热修 2cf6b4f（admin-api 2 处编译损伤）：monitor/gateway 分片 918 条 60 文件、data-bi 全量清零（172 测试绿）、data-warehouse S134/S1541/S1067 机械拆解、kb-service Javadoc。全仓 mvn verify（含测试）BUILD SUCCESS；secrets 扫描无命中；GitNexus HIGH（252 符号/181 文件）逐项人工复核放行；本地 SonarQube 复扫 BLOCKER 清零、CRITICAL 剩 148（批次3 目标）、MAJOR 4168。

## 根因与坑

1. **多模块批次必须全仓 verify 先于 commit**：批次2 修复面覆盖 admin-api/admin-auth/admin-log/kb-service，但收口前只验证了 4 个主力模块，admin-api 两处损伤随 aa4c62c 推上 GitHub 后才被全仓扫描暴露。后续多模块批次一律先全仓 `mvn -s .mvn/settings-v2.xml verify` 再提交。
2. **Lombok @Data 对 static 字段不生成访问器**：机械修复把 `private String code` 改成 `private static String code` 后 getter 消失（编译错 cannot find symbol getCode）；同理 `private final` 注入字段误改 `static final` 无初始化。字段修饰符改动的"机械修复"必须先确认字段语义（实例态 vs 常量态）。
3. **Windows CRLF 归一化虚增提交**：`git add` 大目录时 autocrlf 把 165 个仅行尾差异文件带进提交（352 vs 真实 187）；用 `git diff --cached --ignore-cr-at-eol --stat` 核对真实变更数再提交，commit message 中文件数以忽略行尾为准。
4. **sonarqube-cli 1.13.1 密钥扫描**：`sonar analyze secrets <dir>` 需先 `sonar auth login -s <url> --with-token`（token 走 stdin；state.json 写入需沙箱外权限）；登录后目录级扫描一次覆盖全量变更面，是提交前红线检查的干净入口。
5. **本地 SonarQube 复扫无 Automatic Analysis 冲突**（该坑仅存在于 SonarCloud）：`scripts/sonar-scan.ps1 -ProjectKey ai-demo-v2`（不带 -SkipTests，否则 JaCoCo 门禁因无覆盖率数据失败）上传即生效，CE 处理约 35s。

## 结论

- 复扫残留与下一阶段口径已登记：CRITICAL 148 分布 kb-service 55 / data-warehouse 42 / common 17 / admin-api 13 / 其余 21；规则大头 S1192×43、S1541×39、S134×16、S1067×16、S3776×10、S121×10 + 安全类（S5542×4、S4830×2、S5527、S4790）×8。
- MAJOR 4168（S1176×2180、S109×970、S1774×965、S103×444、S122×288）为批次4 机械类目标。
- 收尾证据链完整：Jira 评论 10081、Notion 07 结论行、TOOLCHAIN.md 补充证据、sync.md/files.json 批次记录。

## 复用条件

- 组织多模块大批量机械修复批次时（验证顺序、提交行尾核对、损伤热修模式）。
- 用 sonarqube-cli 跑提交前密钥扫描或本地复扫时。
- 规划批次3（CRITICAL 清零）与批次4（MAJOR 机械类）时按本笔记的残留分布拆分片。
