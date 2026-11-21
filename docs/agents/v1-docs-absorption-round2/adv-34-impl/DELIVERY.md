# ADV-34-impl 交付报告（10 份模板落地）

**任务状态：** 开发完成，等待人工提交（部分验收项依赖后续规范批准，见未决点）
**任务名称：** ADV-34 模板候选包批准落地　**日期：** 2026-11-21　**执行者：** /root/adv34_impl_templates

## 1. 文件变更清单

| 类型 | 文件 | 原因 |
|---|---|---|
| 新增 | docs/templates/THREAT-MODELING-TEMPLATE.md | 候选包 #1 |
| 新增 | docs/templates/PM-RELEASE-CHECKLIST-TEMPLATE.md | 候选包 #2 |
| 新增 | docs/templates/DBA-CHANGE-REVIEW-TEMPLATE.md | 候选包 #3 |
| 新增 | docs/templates/ADR-TEMPLATE.md | 候选包 #4 |
| 新增 | docs/templates/DELIVERY-TEMPLATE.md | 候选包 #5 |
| 新增 | docs/templates/BUG-REPORT-TEMPLATE.md | 候选包 #6 |
| 新增 | docs/templates/TEST-CASE-TEMPLATE.md | 候选包 #7 |
| 新增 | docs/templates/PRD-TEMPLATE.md | 候选包 #8 |
| 新增 | docs/templates/DESIGN-TEMPLATE.md | 候选包 #9 |
| 新增 | docs/templates/BA-REQUIREMENT-SPEC-TEMPLATE.md | 候选包 #10 |
| 新增 | docs/agents/v1-docs-absorption-round2/adv-34-impl/context.md | 执行上下文（goal/AC/执行模式） |
| 新增 | docs/agents/v1-docs-absorption-round2/adv-34-impl/DELIVERY.md | 本报告 |

docs/templates/ 目录由本次任务创建；未跟踪文件即上述 12 份，无其他工作区改动。未执行任何 Git 提交/推送。

## 2. 逐份改写说明（每份主要改写点）

1. **THREAT-MODELING-TEMPLATE.md**：三段结构（数据流边界/STRIDE 六维/放行结论）保留；剥离 easyvqd 回调示例改「外部系统回调入口」；v1 条款码换 SPEC-AUTHORIZATION/SPEC-CODE-SECURITY/SPEC-DATA-SECURITY/SPEC-SECURE-DEVELOPMENT/SPEC-OBSERVABILITY-OPERATIONS/SPEC-API-DESIGN；按 ADV-31 建议新增「是否涉及 AI 能力或提示词管线」行；放行保持通过/补齐后复审二态；SPEC-SECURITY-GOVERNANCE-01 以 TODO 标记待批准生效后对齐。
2. **PM-RELEASE-CHECKLIST-TEMPLATE.md**：26/29 环境枚举改 <目标环境>/<演练环境>；七类门禁按 v2 工具链重写（Maven verify+JaCoCo 1%+SBOM、Sonar、Stylelint、ESLint、Snyk/Trivy 分工、DBA 演练、env/Nacos、回滚、文档同步+23 项清单）；GW-SEC/vue-review/AGENTS.md 同步等 v1 专有项移除；冒烟改 health 200/UP 口径。
3. **DBA-CHANGE-REVIEW-TEMPLATE.md**：video_detection/vqa_alarm_record 表名与 29 演练库改占位；CDC/Doris 列宽内容剥离为共库标注；v1 DBM/DBT/DBC/DBH/DB-0x 码全部换 SPEC-DBA-OPERATIONS-01~09（已生效）具体条款；Jackson3Config 改「长整型主键配套字符串序列化」；迁移路径 mysql/migration 改 <迁移脚本目录>。
4. **ADR-TEMPLATE.md**：MIG-01 引用换 SPEC-SYSTEM-ARCHITECTURE-04 与 SPEC-TECHNOLOGY-SELECTION-07；决策表结构保留；「Nacos/Compose 配置」改 v2 部署形态表述；技术债台账引用改「实际载体」不写死文件。
5. **DELIVERY-TEMPLATE.md**：DLR-*/ADW 口径换 SPEC-DELIVERY-ACCEPTANCE-01~08 与 SPEC-QUALITY-GATES-05~07；第 5 节质量检查换 v2 组合；23 项清单按 v2 工具链重排：Sonar、Stylelint（npm run lint:css）、ESLint、Snyk 依赖（PR high）、Trivy 镜像（CRITICAL,HIGH ignore-unfixed）、JaCoCo 1% 下限、CycloneDX SBOM、ArchUnit（SPEC-SYSTEM-ARCHITECTURE-08）；CHG-01「AGENTS.md 同步」改 SPEC-DOCUMENTATION-SYNC；git 纪律保留「未授权不 Commit/Push」。
6. **BUG-REPORT-TEMPLATE.md**：环境枚举「本地/26/29/CI」改 <本地/<目标环境>/CI>；SM4 开关剥离改「令牌配置」；INC-*/TSB-*/TD-01 引用换 SPEC-OBSERVABILITY-OPERATIONS-03/06/07 与 SPEC-ENVIRONMENT-CONFIG-01；复测收尾挂 SPEC-DEFECT-RETEST-03 与 SPEC-REGRESSION-TESTING-04；证据增脱敏要求。
7. **TEST-CASE-TEMPLATE.md**：执行环境改 <本地/<目标环境>/CI>；TST-*/UXP-*/FE-*/API-05/BIZ-05/ACC-0x 全部换 v2：SPEC-TEST-CASES-01~08、SPEC-AUTHORIZATION-01/03/07、SPEC-API-DESIGN-02/05、SPEC-INTERACTION-STATE-FEEDBACK-01/06/08、SPEC-BUSINESS-PROCESS-04/07、SPEC-PRODUCT-REQUIREMENTS-05、SPEC-REGRESSION-TESTING-02、SPEC-UI-AUTOMATION；自动化组合保留 JUnit/Vitest/Playwright（与 v2 质量基线一致）并注明 Maven verify 落点。
8. **PRD-TEMPLATE.md**：八段结构保留；PRD-01 引用换 SPEC-PRODUCT-REQUIREMENTS-01~08、SPEC-USER-STORIES-01~05/08；BIZ-* 业务规则登记改 TODO（规范未批准，不伪造条款号）；权限码格式示例剥离；UXP/STA 引用换 SPEC-INTERACTION-STATE-FEEDBACK-01/03/05/06/08；ACC-02/06 换 SPEC-ACCEPTANCE-CRITERIA-01~04/08。
9. **DESIGN-TEMPLATE.md**：GitNexus impact（TC-02）改通用影响分析记录（SPEC-CODE-QUALITY-01）；ARC-*/JAVA-*/VUE-*/FEC-*/TST-*/PFT-*/DEP-*/DB-02/CHG-0x/TD-01 全部换 v2 对应条款（SPEC-SYSTEM-ARCHITECTURE-02/03/05、SPEC-TECHNOLOGY-SELECTION-01/02、SPEC-TRANSACTIONS、SPEC-EXCEPTIONS-AND-LOGGING、SPEC-FRONTEND-COMPONENTS、SPEC-VUE-DEVELOPMENT、SPEC-AUTHORIZATION-07、SPEC-DATABASE-DESIGN、SPEC-DBA-OPERATIONS-07/09、SPEC-ENVIRONMENT-CONFIG-02/03、SPEC-API-DESIGN-08、SPEC-UNIT-TESTS、SPEC-API-TESTS、SPEC-UI-AUTOMATION、SPEC-REGRESSION-TESTING-02、SPEC-ACCEPTANCE-CRITERIA-03、SPEC-DEPLOYMENT-05/06/07）；四件套保留并挂已生效条款。
10. **BA-REQUIREMENT-SPEC-TEMPLATE.md**：泳道/词典/状态机/NFR/存量迁移五段结构保留；15-domain-engineering 的 BA-01/DDD-01/BA-04/RBP 引用换 v2 已生效组：SPEC-BUSINESS-PROCESS-01/02/03/05/07/08、SPEC-USER-STORIES-01~04、SPEC-DATA-DICTIONARY、SPEC-PRODUCT-REQUIREMENTS-05、SPEC-ACCEPTANCE-CRITERIA-03、SPEC-AUTHORIZATION-01/05、SPEC-DATA-SECURITY-01/05。

## 3. 引用对齐清单（模板引用 → v2 生效规范）

| 模板内引用 | 规范文件 | 状态 |
|---|---|---|
| SPEC-DBA-OPERATIONS-01~09 | docs/standards/database/dba-operations.md | 已生效（APPROVED） |
| SPEC-DATABASE-DESIGN | docs/standards/database/database-design.md | 已生效 |
| SPEC-SYSTEM-ARCHITECTURE-02/03/04/05/08 | docs/standards/architecture/system-architecture.md | 已生效 |
| SPEC-TECHNOLOGY-SELECTION-01/02/07 | docs/standards/architecture/technology-selection.md | 已生效 |
| SPEC-DELIVERY-ACCEPTANCE-01~08 | docs/standards/orchestration/delivery-acceptance.md | 已生效 |
| SPEC-QUALITY-GATES-01~08 | docs/standards/testing/quality-gates.md | 已生效 |
| SPEC-CODE-QUALITY-01/03/08 | docs/standards/testing/code-quality.md | 已生效 |
| SPEC-DEPENDENCY-SECURITY-02/03 | docs/standards/security/dependency-security.md | 已生效（D-02 口径） |
| SPEC-INTERACTION-STATE-FEEDBACK-01/03/05/06/08 | docs/standards/interaction/state-feedback.md | 已生效（verify 有他人进行中改动告警，见 §5） |
| SPEC-OBSERVABILITY-OPERATIONS-02/03/05/06/07 | docs/standards/deployment/observability-operations.md | 已生效 |
| SPEC-DEFECT-RETEST-03 | docs/standards/acceptance/defect-retest.md | 已生效 |
| SPEC-REGRESSION-TESTING-02/04 | docs/standards/testing/regression-testing.md | 已生效 |
| SPEC-TEST-CASES-01~08 | docs/standards/testing/test-cases.md | 已生效 |
| SPEC-UNIT-TESTS / SPEC-API-TESTS / SPEC-UI-AUTOMATION | docs/standards/testing/ | 已生效（组引用） |
| SPEC-ACCEPTANCE-CRITERIA-01~04/08 | docs/standards/product/acceptance-criteria.md | 已生效 |
| SPEC-PRODUCT-REQUIREMENTS-01~08 | docs/standards/product/product-requirements.md | 已生效 |
| SPEC-USER-STORIES-01~05/08 | docs/standards/product/user-stories.md | 已生效 |
| SPEC-BUSINESS-PROCESS-01/02/03/04/05/07/08 | docs/standards/product/business-process.md | 已生效 |
| SPEC-DATA-DICTIONARY | docs/standards/data-warehouse/data-dictionary.md | 已生效 |
| SPEC-API-DESIGN-02/04/05/08 | docs/standards/api/api-design.md | 已生效 |
| SPEC-AUTHORIZATION-01/02/03/05/06/07 | docs/standards/security/authorization.md | 已生效 |
| SPEC-CODE-SECURITY-03/14/15 | docs/standards/security/code-security.md | 已生效 |
| SPEC-DATA-SECURITY-01/03/04/05 | docs/standards/security/data-security.md | 已生效 |
| SPEC-SECURE-DEVELOPMENT-05/06/08 | docs/standards/security/secure-development.md | 已生效 |
| SPEC-EXCEPTIONS-AND-LOGGING / SPEC-TRANSACTIONS / SPEC-SPRING-BOOT-DEVELOPMENT | docs/standards/backend/ | 已生效（组引用） |
| SPEC-FRONTEND-COMPONENTS / SPEC-VUE-DEVELOPMENT | docs/standards/frontend/ | 已生效（组引用） |
| SPEC-ENVIRONMENT-CONFIG-01/02/03/04 | docs/standards/deployment/environment-config.md | 已生效 |
| SPEC-DEPLOYMENT-01/02/04/05/06/07 | docs/standards/deployment/deployment.md | 已生效 |
| SPEC-DOCUMENTATION-SYNC-01/02/07 | docs/standards/documentation/documentation-sync.md | 已生效 |
| docs/quality/DECISIONS.md D-01/D-02 | docs/quality/DECISIONS.md | 已生效 |
| SPEC-SECURITY-GOVERNANCE-01 | 提案 ADV-31-SC-001 | TODO：批准生效后对齐 |
| 业务规则登记规范（v1 BIZ-*） | C1 候选 | TODO：批准生效后对齐 |

工具链重排口径（DELIVERY 23 项与 PM 放行门禁共用）：AGENTS.md 技术栈基线 + docs/quality/DECISIONS.md（Stylelint 入口 npm run lint:css；Snyk PR/high 与 Trivy 镜像 CRITICAL,HIGH ignore-unfixed 分工）+ JaCoCo 1% 下限 + CycloneDX SBOM + ArchUnit 架构红线（SPEC-SYSTEM-ARCHITECTURE-08）。

## 4. SHA256 清单（Get-FileHash 原始输出，2026-11-21）

```text
ADR-TEMPLATE.md : 136900879D0BFB8545741D891C045BDB916393A9BACC2A4E3D30CAA253E45F99
BA-REQUIREMENT-SPEC-TEMPLATE.md : 0F1AA0667A60FFBD54BF4C73C92EBD70F64533E8700C3EA2E28F55187CE51419
BUG-REPORT-TEMPLATE.md : 98A4FA228C8ADFECC69EA5E9229D8A2A6C31D836C9FD08CB1E6877E0B815D91C
DBA-CHANGE-REVIEW-TEMPLATE.md : 0E5BEE87C94E36F4DEBAAA5BA09B3C5639C8C12433806E0CA9166046F7F98373
DELIVERY-TEMPLATE.md : A800C5DB9DD942A01B66BEE50D6DE4E5D9E5DA40F15C36BBD92B7C9C74278063
DESIGN-TEMPLATE.md : 8729456B43F0A6F471BAABAE683C80AC049A7B62109D9EDE0979E5F093AEE441
PM-RELEASE-CHECKLIST-TEMPLATE.md : 0220F5CB593F1528117C1766B94AF3483F8762F416F85CB5B17ABB098C93253E
PRD-TEMPLATE.md : 85D2F5C8DD61C280744107C23702D125BEB7F06F87E5D7229DFD00570D386948
TEST-CASE-TEMPLATE.md : BE8105A17DAF256A35310B37ED491780F7EC9CE33D5A1DAD778AEF4A981FA2C3
THREAT-MODELING-TEMPLATE.md : 41979E212701622F40ABC9C5B9C7BE9F7B8BF3D218F6238BFBD9FD0CF8DEFEAA
```

命令：Get-ChildItem 'docs/templates' -File | Sort-Object Name | Get-FileHash -Algorithm SHA256（逐文件输出路径部分略，仅列名称）。

## 5. 自测记录

1. v1 环境绑定残留扫描（关键词：26、29、easyvqd、video_detection、vqa、SM4、麒麟、openEuler、Doris、Jackson3 及 v1 条款码前缀 INC-/TSB-/TST-/UXP-/STA-/DBM-/DBT-/DBC-/DBH-/DGO-/DEP-/BIZ-/FE-/FEC-/PFT-/RBP-/MIG-/PM-04/RCM-04/ADW/SOP-0）：docs/templates/ 仅命中 PRD-TEMPLATE.md 第 40 行 TODO 说明行（描述「v1 BIZ-* 未批准」本身，非残留引用），其余零命中。
2. py -3 .agents/tools/verify_agents.py：两次运行均退出码 1。写入模板后首跑：status=FAIL，checks=1619，passed=1613，failed=6；写入本目录（adv-34-impl/）两份记录后复跑：checks=1621，passed=1615，failed=6（本单新增 2 项检查全部通过）。失败项全部归属 docs/standards/**（data-warehouse/data-warehouse.md、interaction/state-feedback.md 的 approved content 与 metadata/approval digest 共 6 项），为他人进行中的未提交改动，与本单写域无关；本单目录（docs/templates/、adv-34-impl/）无任何失败项，验证器 scope 为「Agent design files and approval consistency only」，不校验 templates 目录。
3. 每份头部含「模板适用」行；全部中文；PRIVATE_DELIVERY_HANDOVER 与 UX_DESIGN_REVIEW 未落盘。

## 6. 未决点

1. SPEC-SECURITY-GOVERNANCE（ADV-31-SC-001）批准生效后，THREAT-MODELING-TEMPLATE.md 头部引用需对齐正式条款号并移除 TODO（已留标记）。
2. 业务规则登记规范（v1 BIZ-*，C1 候选）批准生效后，PRD-TEMPLATE.md 第 4 节 TODO 需对齐正式条款号/登记载体并移除 TODO。
3. verify_agents.py 的 6 项失败属 standards 域他人进行中改动，需对应执行单元收口后复跑；本单不触碰。
4. catalog/index/approvals 登记与 Jira 关联由主控统一收口（本单未动）。

