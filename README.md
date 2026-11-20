# ai-demo-v2

企业级 AI 原生知识管理平台 v2。技术栈与版本基线见 [AGENTS.md](AGENTS.md)，工具链清单见 [docs/quality/TOOLCHAIN.md](docs/quality/TOOLCHAIN.md)，门禁口径见 [docs/quality/DECISIONS.md](docs/quality/DECISIONS.md)。

## 目录地图

| 目录 / 文件 | 放什么 | 说明 |
| --- | --- | --- |
| `src/` | Java 源码 | Maven 约定，根目录单模块，包名 `ai.demo.v2` |
| `docs/` | 项目文档 | `quality/TOOLCHAIN.md` 清单、`quality/DECISIONS.md` 门禁口径 |
| `quality/` | 质量与测试资产 | `playwright/` E2E、`postman/` 接口集合、`jmeter/` 性能计划 |
| `ops/` | 部署与运维资产 | `docker/Dockerfile`、`prometheus/` 抓取与告警 |
| `scripts/` | 本仓库脚本 | `sonar-scan.ps1`、`run-jmeter.ps1` |
| `.artifacts/` | 本地运行产物（gitignore） | JMeter 报告、Playwright 报告、测试结果 |
| `.github/workflows/` | CI 流水线 | stylelint / eslint / snyk / trivy |
| `pom.xml` | 依赖与版本收口 | 版本只写在 properties / dependencyManagement |
| `package.json` | 前端工具链 | lint、E2E、API 回归脚本入口 |
| `sonar-project.properties` | Sonar 扫描范围 | 必须在根目录 |

## 常用命令

| 目的 | 命令 |
| --- | --- |
| 编译 + 单测 + 覆盖率门禁 | `mvn -s .mvn/settings-v2.xml verify` |
| Sonar 扫描 | `powershell -File scripts\sonar-scan.ps1` |
| 样式 / JS 规范 | `npm run lint` |
| E2E（需应用已启动） | `npm run test:e2e` |
| 接口回归（需应用已启动） | `npm run test:api` |
| 性能测试 | `pwsh scripts/run-jmeter.ps1` |
| 镜像构建 | `docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .` |
| 镜像运行 | `docker run -d --name ai-demo-v2 -p 8080:8080 ai-demo-v2:local` |
| 启动自检 | `curl http://localhost:8080/actuator/health` → `{"status":"UP"}` |
| 指标自查 | `curl http://localhost:8080/actuator/prometheus` |

## 约定

- 参考工程 `C:\Users\Administrator\IdeaProjects4\ai-demo` **只读**，需要什么就抄进本仓库，不改动它。
- 本地 Maven 统一加 `-s .mvn/settings-v2.xml`：全局腾讯镜像当前 TLS 握手失败，该文件只作用于本仓库。
 - 运行产物统一写 `.artifacts/`，根目录只留源码、配置与入口脚本。
