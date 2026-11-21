# STRIDE 威胁建模评审单

> **模板适用**：新增微服务、新增对外/回调接口、第三方引擎集成、文件导入/执行能力、鉴权或加密机制变更，以及 AI 能力或提示词管线变更（对齐 SPEC-SECURITY-GOVERNANCE-01，批准生效后对齐条款号并移除 TODO）。

> TODO(ADV-34)：SPEC-SECURITY-GOVERNANCE 为提案 ADV-31-SC-001；批准生效后，将本文件中占位引用替换为正式条款号。

## 1. 评审对象与数据流边界

| 字段 | 内容 |
|---|---|
| 特性 / 模块名称 | |
| 信任边界变化 | （例：新增外部系统回调入口） |
| 涉及敏感资产 | （口令 / 凭据 / 手机号 / 审计日志 / 业务核心配置） |
| 是否涉及 AI 能力或提示词管线 | [ ] 否 / [ ] 是（说明输入来源、工具权限与数据外发范围） |
| 评审人（安全 / 架构师） | |

## 2. STRIDE 六维威胁排查表

| 维度 | 识别到的潜在威胁场景 | 缓解控制措施（代码/配置/网络） | 对应权威条款 | 验证方式 |
|---|---|---|---|---|
| **S 仿冒** | | | SPEC-AUTHORIZATION-01/02、SPEC-CODE-SECURITY-03 | |
| **T 篡改** | | | SPEC-CODE-SECURITY-14/15、SPEC-OBSERVABILITY-OPERATIONS-02 | |
| **R 抵赖** | | | SPEC-OBSERVABILITY-OPERATIONS-02、SPEC-API-DESIGN-04 | |
| **I 信息泄露** | | | SPEC-DATA-SECURITY-03/04、SPEC-CODE-SECURITY-15 | |
| **D 拒绝服务** | | | SPEC-SECURE-DEVELOPMENT-08 | |
| **E 权限提升** | | | SPEC-AUTHORIZATION-01~03/05/06、SPEC-SECURE-DEVELOPMENT-05/06 | |

## 3. 残余风险与放行结论

- 残余风险及接受人（须由用户/安全负责人拍板）：
- 评审结论：[ ] 通过 / [ ] 补齐缓解措施后复审

