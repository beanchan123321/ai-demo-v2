# docs/ —— 项目文档

| 路径 | 内容 |
| --- | --- |
| `docs/quality/TOOLCHAIN.md` | 工具链清单：用途、绑定位置、命令、验证证据 |
| `docs/quality/DECISIONS.md` | 质量门禁的决策记录（与 v1 口径差异都记在这里） |

分流规则：

- **规范类**（怎么想、为什么这么定）进 `docs/`，随代码走，改了就提 PR。
- **资产类**（配置、用例、计划）进 `quality/` / `ops/` / `scripts/`。
- **对外文档站**（Docusaurus，`website/docs`）本期不同步，见 Jira ADV-2 的范围说明。
- **项目主页与阶段目标**在 Notion（ai-demo-v2 页面），这里只留仓库内自洽的技术文档。
