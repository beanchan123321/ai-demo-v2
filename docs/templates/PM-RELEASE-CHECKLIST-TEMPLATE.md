# PM 发版放行检查单（Go / No-Go）

> **模板适用**：重要版本或跨服务联动发版前的正式放行评审（对齐 SPEC-DEPLOYMENT-01/02/04/05/06/07 与 SPEC-ENVIRONMENT-CONFIG-01~04）。

## 1. 发布概览

| 字段 | 内容 |
|---|---|
| 发布版本 / 迭代 | |
| 目标环境 | <目标环境>（制品用摘要锚定，避免 latest 或临时源，SPEC-DEPLOYMENT-04） |
| 涉及服务与 Commit/Tag | |
| 同发耦合服务 | |
| 发布负责人 / 审批人 | |

## 2. Go / No-Go 强制门禁

| 类别 | 检查项 | 证据 / 链接 | 状态（Go/No-Go/NA） |
|---|---|---|---|
| **质量门禁** | Maven verify 通过（Surefire 发现数 + JaCoCo ≥1% + CycloneDX SBOM 产物，SPEC-QUALITY-GATES-02） | | |
| **质量门禁** | SonarQube 扫描完成，无未处置新增问题 | | |
| **前端门禁** | npm run lint:css 通过（Stylelint，docs/quality/DECISIONS.md D-01 口径） | | |
| **前端门禁** | ESLint 零警告（SPEC-QUALITY-GATES-03）；前端构建通过 | | |
| **安全合规** | Snyk 依赖扫描（PR，阈值 high）通过；镜像 Trivy（CRITICAL,HIGH，ignore-unfixed）通过（D-02 口径） | | |
| **DBA 变更** | 正向 + 回滚脚本已在 <演练环境> 演练通过；无锁表风险（SPEC-DBA-OPERATIONS-05/07） | | |
| **配置与环境** | 新增 env 已同步 <目标环境> 配置；Nacos 变更清单明确（SPEC-ENVIRONMENT-CONFIG-02/04） | | |
| **回滚预案** | 上一代制品锚点与逆序回滚步骤已确认（应用 + 配置 + 数据兼容，SPEC-DEPLOYMENT-06/07） | | |
| **文档同步** | 相关文档同步核对完成（SPEC-DOCUMENTATION-SYNC-01/02）；交付 23 项清单全绿（SPEC-DELIVERY-ACCEPTANCE 口径） | | |

## 3. 放行结论与冒烟记录

- 放行结论：[ ] **GO（允许发布）** / [ ] **NO-GO（阻断，见下方待修项）**
- 发布后冒烟验证（health 200/UP / Nacos / 登录 / 网关 401 / 改动域界面）：
- 备注与遗留观察项：

