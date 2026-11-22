# docs/ —— 项目文档

| 路径 | 内容 |
| --- | --- |
| `docs/product/DATA-PLATFORM-PRD-V1.0.md` | 数据仓与BI看板 V1.0 基线 PRD（需求+产品方案合并版，REQ/ACC/PROD-F 编号事实源） |
| `docs/architecture/data-warehouse.md` | data-warehouse 技术开发文档（数据管理平面：数据源/数据集/同步/物化/发布 API） |
| `docs/architecture/data-bi.md` | data-bi 技术开发文档（分析呈现平面：看板/图表/分享/行列权限/模板/驾驶舱） |
| `docs/architecture/data-warehouse-and-bi.md` | （已归档）历史迁移技术方案，内容已拆分至上述两份服务文档 |
| `docs/quality/TOOLCHAIN.md` | 工具链清单：用途、绑定位置、命令、验证证据 |
| `docs/quality/DECISIONS.md` | 质量门禁的决策记录（与 v1 口径差异都记在这里） |

分流规则：

- **规范类**（怎么想、为什么这么定）进 `docs/`，随代码走，改了就提 PR。
- **资产类**（配置、用例、计划）进 `quality/` / `ops/` / `scripts/`。
- **对外文档站**（Docusaurus，`website/docs`）本期不同步，见 Jira ADV-2 的范围说明。
- **项目主页与阶段目标**在 Notion（ai-demo-v2 页面），这里只留仓库内自洽的技术文档。
