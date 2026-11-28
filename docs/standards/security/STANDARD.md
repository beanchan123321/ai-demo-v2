---
id: STD-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: security_engineer
---

# 安全领域总则

## 1. 目的和适用范围

认证、对象权限、依赖、镜像、敏感数据。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 权限校验 | `docs/standards/security/authorization.md` | 默认拒绝与对象归属校验 |
| 代码安全 | `docs/standards/security/code-security.md` | 密钥注入外部命令红线 |
| 数据安全 | `docs/standards/security/data-security.md` | 分级采集加密与密钥轮换 |
| 依赖安全 | `docs/standards/security/dependency-security.md` | Snyk/Trivy分工与SBOM |
| 项目安全基线 | `docs/standards/security/project-security.md` | 账号五类制fail-closed |
| RBAC 工程 | `docs/standards/security/rbac-engineering.md` | 权限码唯一源与三权互斥 |
| 安全开发 | `docs/standards/security/secure-development.md` | 输入校验上传与SSRF |
| 安全治理 | `docs/standards/security/security-governance.md` | STRIDE建模与处置SLA |
| 安全测试 | `docs/standards/security/security-testing.md` | 越权注入与AI提示注入 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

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

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [安全开发规范](secure-development.md)：8条规则，security_engineer，security-audit
- [权限规范](authorization.md)：8条规则，security_engineer，security-audit
- [数据安全规范](data-security.md)：8条规则，security_engineer，security-audit
- [依赖安全规范](dependency-security.md)：8条规则，security_engineer，security-audit
- [安全测试规范](security-testing.md)：8条规则，security_engineer，security-audit

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：仅环境注入 SNYK_TOKEN；报告存规则ID/文件/影响与脱敏片段，不保存凭据原文。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（鉴权 / 密钥 / XSS）

```java
// ✅ 推荐：对象归属校验防 IDOR + 密钥走配置注入
@PreAuthorize("hasRole('USER')")
public Doc get(Long id) {
    Doc doc = docMapper.selectById(id);
    if (doc == null || !doc.getDeptId().equals(currentUser.getDeptId())) {
        throw new ForbiddenException("无权访问该资源");
    }
    return doc;
}

@Value("${dashscope.api-key}")
private String apiKey; // 密钥由环境变量/配置中心注入，不硬编码
```

```vue
<!-- ❌ 禁止：未过滤 v-html（XSS）+ 前端硬编码密钥 -->
<div v-html="rawContent"></div>
```

## 8. 工具、验证和证据

实际探测扫描器与规则，再运行选定扫描；失败/未授权单独报告。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


