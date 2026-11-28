---
id: STD-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 安全领域总则

## 1. 目的和适用范围

认证、对象权限、依赖、镜像、敏感数据。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-SECURE-DEVELOPMENT-01 | 入口校验类型/长度/范围，输出按HTML/URL/SQL上下文编码或参数绑定 | 注入/XSS/SQL恶意输入负例 |
| SPEC-SECURE-DEVELOPMENT-02 | 上传限制体积、数量、真实类型和解析资源，文件名随机化并存非执行位置 | 扩展伪装/路径穿越/压缩炸弹测试 |
| SPEC-AUTHORIZATION-01 | 默认拒绝，最小权限，服务端每个敏感动作执行授权 | 未显式授予动作均拒绝 |
| SPEC-AUTHORIZATION-02 | 身份从可信认证上下文获得，不信任请求userId/tenantId | 伪造身份/租户参数负例 |
| SPEC-DATA-SECURITY-01 | 字段按公开/内部/敏感分级，注明用途、拥有者和保留 | 分类覆盖文件、向量、缓存和日志 |
| SPEC-DATA-SECURITY-02 | 只采集任务必需数据，测试用合成/脱敏样本 | 无生产原文或个人数据复制 |
| SPEC-DEPENDENCY-SECURITY-01 | 依赖来源和版本锁定可查，Java根POM统一，npm沿用lockfile | 清单与解析版本对应 |
| SPEC-DEPENDENCY-SECURITY-02 | PR依赖扫描用Snyk/high，镜像用Trivy/critical,high ignore-unfixed | 遵守D-02不重复PR扫描 |
| SPEC-SECURITY-TESTING-01 | 先定环境/目标/账户/时间/负载和禁止动作，默认不测生产 | 实际请求与授权范围一致 |
| SPEC-SECURITY-TESTING-02 | 覆盖认证/授权/租户/注入/XSS/SSRF/上传按风险选用 | 威胁→用例→结果映射 |

## 5. 推荐实施顺序与依赖

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

独立细则：

- [安全开发规范](secure-development.md)：8条规则，security_engineer，security-audit
- [权限规范](authorization.md)：8条规则，security_engineer，security-audit
- [数据安全规范](data-security.md)：8条规则，security_engineer，security-audit
- [依赖安全规范](dependency-security.md)：8条规则，security_engineer，security-audit
- [安全测试规范](security-testing.md)：8条规则，security_engineer，security-audit

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：仅环境注入 SNYK_TOKEN；报告存规则ID/文件/影响与脱敏片段，不保存凭据原文。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

实际探测扫描器与规则，再运行选定扫描；失败/未授权单独报告。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


