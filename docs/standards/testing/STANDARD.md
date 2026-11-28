---
id: STD-TESTING
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: ai_test_engineer
---

# 测试领域总则

## 1. 目的和适用范围

单元、集成、API、UI、回归与证据。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 代码质量分析 | `docs/standards/testing/code-quality.md` | diff驱动分级与静态检查 |
| Sonar 扫描 | `docs/standards/testing/sonar-rules.md` | 模块路径扫描与Gate核验 |
| Code Review | `docs/standards/testing/code-review.md` | 实现评审分离与发现定位 |
| 质量门禁 | `docs/standards/testing/quality-gates.md` | verify门禁聚合与状态分离 |
| 测试策略 | `docs/standards/testing/test-strategy.md` | 风险驱动分层与mock边界 |
| 测试用例 | `docs/standards/testing/test-cases.md` | 唯一ID正负例与边界值 |
| 单元测试 | `docs/standards/testing/unit-tests.md` | 行为断言与三态单测覆盖 |
| API 测试 | `docs/standards/testing/api-tests.md` | 环境核验与响应契约断言 |
| UI 自动化 | `docs/standards/testing/ui-automation.md` | 稳定定位与用户事件断言 |
| 回归测试 | `docs/standards/testing/regression-testing.md` | 先复现原缺陷与影响范围 |

测试双轨口径：JaCoCo 1% 仅为仓库存量构建防回归下限；本次任务新增/修改的核心业务逻辑必须补齐正常、边界、异常三类单测，不得以 1% 空门槛宣称测试通过。分层边界：单元测试覆盖服务/Mapper 内部逻辑与异常分支；集成测试覆盖跨模块协作与配置装配；API 测试覆盖网关路由与统一响应契约；UI 测试覆盖页面四态与关键交互。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-CODE-QUALITY-01 | 先读diff和调用者再分析，区分新增问题/既有债务/误报 | 每条发现有文件行与触发条件 |
| SPEC-CODE-QUALITY-02 | 按正确性、安全、性能、可维护性定级，说明实际影响 | 不以风格偏好抬高严重度 |
| SPEC-SONAR-RULES-01 | 先确认Scanner、服务器、认证与项目绑定，未运行不得报Sonar通过 | 版本及分析ID可查 |
| SPEC-SONAR-RULES-02 | 按模块路径扫描，sources/tests/binaries/coverage路径真实存在 | 配置与文件匹配 |
| SPEC-CODE-REVIEW-01 | 审查者与实现者分离，读取实际文件与调用关系，不只看总结 | 记录实现者/评审者及源码摘要 |
| SPEC-CODE-REVIEW-02 | 检查正确性、边界、权限、数据一致性、资源、并发与兼容 | 风险清单逐项有依据 |
| SPEC-QUALITY-GATES-01 | 以docs/quality/DECISIONS为正式口径，新增阈值先评审 | 不改1%覆盖/现有lint设置 |
| SPEC-QUALITY-GATES-02 | java-verify要求Surefire发现数、JaCoCo检查和SBOM产物，compile不替代 | 退出码及实际报告核对 |
| SPEC-TEST-STRATEGY-01 | AC和风险驱动测试层次，避免所有验证都堆E2E | 每风险有合适层次与理由 |
| SPEC-TEST-STRATEGY-02 | 区分单元、集成、服务API和浏览器交互，mock明确标识 | 报告不得混用实际与替身 |
| SPEC-TEST-CASES-01 | 用例唯一ID关联AC/风险，包含前提、输入、步骤、预期和清理 | 独立接手者可执行 |
| SPEC-TEST-CASES-02 | 正例与负例分开，采用边界值/等价类而非堆重复样本 | 用例差异有覆盖意义 |
| SPEC-UNIT-TESTS-01 | 测试公开可观察行为和业务不变量，避免复制同一算法做期望 | 期望来源是AC而非实现 |
| SPEC-UNIT-TESTS-02 | 每个测试聚焦清晰场景，命名描述条件和结果 | 失败能定位业务条件 |
| SPEC-API-TESTS-01 | 先验证实际目标地址和环境，不默认调用生产/外网 | 报告最终baseURL和路径 |
| SPEC-API-TESTS-02 | 路径规范化防双斜杠/绝对URL覆盖，禁携带凭证到错误域 | 构造URL与最终请求核对 |
| SPEC-UI-AUTOMATION-01 | 明确页面已存在且服务可达；HTTP请求测试不冒充浏览器UI测试 | 报告测试类型与实际页面 |
| SPEC-UI-AUTOMATION-02 | 优先role/label/test-id稳定定位，避免依赖像素或层级选择器 | 定位与可访问语义一致 |
| SPEC-REGRESSION-TESTING-01 | 先复现原缺陷并保存失败，不能仅看修复后绿灯 | 原输入与原始失败可查 |
| SPEC-REGRESSION-TESTING-02 | 范围来自影响图和共享依赖，区分必须/抽样/不适用 | 每选择有依据 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [代码质量规范](code-quality.md)：8条规则，code_reviewer，quality-check
- [Sonar 规则规范](sonar-rules.md)：8条规则，code_reviewer，quality-check
- [Code Review 规范](code-review.md)：8条规则，code_reviewer，quality-check
- [质量门禁规范](quality-gates.md)：8条规则，code_reviewer，quality-check
- [测试策略规范](test-strategy.md)：8条规则，ai_test_engineer，test-generation
- [测试用例规范](test-cases.md)：8条规则，ai_test_engineer，test-generation
- [单元测试规范](unit-tests.md)：8条规则，ai_test_engineer，test-generation
- [API 测试规范](api-tests.md)：8条规则，ai_test_engineer，test-generation
- [UI 自动化规范](ui-automation.md)：8条规则，ai_test_engineer，test-generation
- [回归测试规范](regression-testing.md)：8条规则，ai_test_engineer，test-generation

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：健康正例通过；外层回归执行真实 smoke，对401/404/DOWN预期非0；保存每个子命令退出码。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

system-tests/health-regression/java-verify，检查发现数、失败和未覆盖范围。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


