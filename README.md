# ai-demo-v2

企业智能中枢（Enterprise Intelligence Hub）v2，统一建设数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力。技术栈与版本基线见 [AGENTS.md](AGENTS.md)，工具链清单见 [docs/quality/TOOLCHAIN.md](docs/quality/TOOLCHAIN.md)，门禁口径见 [docs/quality/DECISIONS.md](docs/quality/DECISIONS.md)。

## 目录地图

| 目录 / 文件 | 放什么 | 说明 |
| --- | --- | --- |
| `common/` | 公共模块（工具类、统一响应、异常与基础设施封装） | 所有服务共享，禁止互相反向依赖 |
| `api/` | 微服务模块集 | `admin-api`、`admin-auth`、`admin-log`、`data-warehouse`、`data-bi`、`monitor-service`、`kb-service`，各自 `src/main/java` 独立打包 |
| `gateway/admin-gateway/` | 网关服务 | 统一入口、鉴权与路由（`/api/**`） |
| `web/` | 微前端工作区（pnpm） | `web/apps/*` 应用与 `web/packages/shared` 共享包 |
| `docs/` | 项目文档 | `quality/TOOLCHAIN.md` 清单、`quality/DECISIONS.md` 门禁口径 |
| `quality/` | 质量与测试资产 | `playwright/` E2E、`postman/` 接口集合、`jmeter/` 性能计划 |
| `ops/` | 部署与运维资产 | `docker/Dockerfile`、`prometheus/` 抓取与告警 |
| `scripts/` | 本仓库脚本 | `sonar-scan.ps1`、`run-jmeter.ps1` |
| `.artifacts/` | 本地运行产物（gitignore） | JMeter 报告、Playwright 报告、测试结果 |
| `.github/workflows/` | CI 流水线 | stylelint / eslint / snyk / trivy |
| `pom.xml` | 依赖与版本收口 | 版本只写在 properties / dependencyManagement |
| `package.json` | 前端工具链 | lint、E2E、API 回归脚本入口 |
| `sonar-project.properties` | Sonar 扫描范围 | 必须在根目录 |

## 配置文件在哪（已在资源管理器隐藏）

根目录的配置文件都设置了 Windows 隐藏属性，默认在资源管理器里看不到。需要查看或编辑时，在资源管理器「查看 → 显示 / 隐藏的项目」里勾选显示隐藏文件，或直接用 VS Code / IntelliJ 打开本目录（IDE 不受隐藏属性影响）。

| 配置文件 | 管什么 | 为什么不能挪走 |
| --- | --- | --- |
| `pom.xml` | 依赖版本收口、Surefire、JaCoCo、CycloneDX、Boot 打包插件 | Maven 只在项目根查找，挪走等于换项目 |
| `package.json` / `package-lock.json` | npm 脚本入口（lint / e2e / api）、devDependencies 锁定 | npm 与 CI 都在根解析 |
| `eslint.config.js` | ESLint 9 flat config，含 Vue 插件与 ignore 范围 | ESLint 9 默认在根查找，IDE 语言服务也走这里 |
| `.stylelintrc.json` / `.stylelintignore` | CSS / Vue 样式规则与忽略范围 | Stylelint 默认在根查找 |
| `sonar-project.properties` | Sonar 扫描的 sources / tests / 排除项、产物目录 | sonar-scanner 只在根读取 |
| `.dockerignore` | 镜像构建上下文裁剪（排除 target、node_modules、.artifacts） | 必须与构建上下文根同级 |
| `.mvn/settings-v2.xml` | 本仓库专用 Maven 镜像（aliyun），口径隔离 | `.mvn/` 是 Maven 约定的项目级配置目录 |
| `.env.quality.local` | 本地质量工具凭据（Sonar token 等），已 gitignore | 脚本按根路径读取，不入库 |
| `.github/workflows/quality.yml` | CI 门禁：ESLint / Stylelint / Snyk / Trivy | GitHub 只认这个固定路径 |
| `.codex/` | 仓库级 Agent 配置（13 个 Agent TOML 与项目 Codex 配置） | 已入库分发，Agent 定义随仓库版本统一 |
| `.agent/` | 双端 Agent 运行资产 | `rules/` 规范触发入口、`agents/` Antigravity 子代理、`skills/` 技能、`tools/` 校验与同步脚本、`workflows/` 流程入口 |
| `.agents/` | Codex 侧 Skills 镜像（由 `.agent/tools/sync_codex_skills.py` 从 `.agent/skills/` 同步） | 普通 `ls` 扫描路径，双端 Skills 共享 |

原则：**入口类配置留在根目录并隐藏，业务与资产按职责进子目录**。把它们搬进 `config/` 只是看起来整齐，代价是 IDE 插件、CI、Maven、npm 全部要改路径，属于负收益。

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
