---
id: STD-TESTING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 测试领域总则

## 1. 目的和适用范围

单元、集成、API、UI、回归与证据。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-CODE-QUALITY-01 | 先读diff和调用者再分析，区分新增问题/既有债务/误报 | 每条发现有文件行与触发条件 |
| SPEC-CODE-QUALITY-02 | 按正确性、安全、性能、可维护性定级，说明实际影响 | 不以风格偏好抬高严重度 |
| SPEC-SONAR-RULES-01 | 先确认Scanner、服务器、认证与项目绑定，未运行不得报Sonar通过 | 版本及分析ID可查 |
| SPEC-SONAR-RULES-02 | 根单模块按根目录扫描，sources/tests/binaries/coverage路径真实存在 | 配置与文件匹配 |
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

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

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

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：健康正例通过；外层回归执行真实 smoke，对401/404/DOWN预期非0；保存每个子命令退出码。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

system-tests/health-regression/java-verify，检查发现数、失败和未覆盖范围。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


