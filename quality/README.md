# quality/ —— 质量与测试资产

这里只放"工具配置与测试用例"，运行产物一律落到仓库根的 `.artifacts/`（已 gitignore）。

| 子目录 | 内容 | 入口 |
| --- | --- | --- |
| `playwright/` | 前端 E2E：`playwright.config.js` + `tests/` 用例 | `npm run test:e2e` |
| `postman/` | 接口集合与环境变量（newman 可跑） | `npm run test:api` |
| `jmeter/` | 性能测试计划 `.jmx` | `pwsh scripts/run-jmeter.ps1` |

约定：

- 用例里的目标地址走环境变量（`E2E_BASE_URL`、Postman `baseUrl`），不写死 IP。
- 新增测试资产先建子目录再放进去，不在根目录散落 `.jmx` / `.json` / 报告。
- 工具链全量与验证证据见 `docs/quality/TOOLCHAIN.md`。
