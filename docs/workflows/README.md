# 标准工作流

状态 APPROVED。12 类工作流的可读说明与 JSON 一一对应，按任务实际范围使用；不默认启动全部 Agent 或工具。批准见 [记录](../agents/approvals/ADV-12-approved.json)。

| Workflow | 用途 |
| --- | --- |
| [feature-development](feature-development.md) | 新增业务能力或完整功能变更 |
| [bug-fixing](bug-fixing.md) | 已复现缺陷或确定可验证的失败 |
| [requirement-analysis](requirement-analysis.md) | 目标含糊、业务流程/权限/状态待定义 |
| [architecture-design](architecture-design.md) | 跨模块边界、数据/API/性能方案或技术决策需求 |
| [ui-design](ui-design.md) | 新增/修改信息架构、界面、组件或交互 |
| [code-review](code-review.md) | 有需要审查的改动集、缺陷修复或质量问题 |
| [test-generation](test-generation.md) | 需求/缺陷缺少有效测试或覆盖证据 |
| [quality-check](quality-check.md) | 阶段交付、修复后复验、质量汇总 |
| [security-audit](security-audit.md) | 新攻击面/认证权限/依赖/上传/AI工具或安全风险 |
| [responsive-check](responsive-check.md) | 页面/布局/交互变化、多端或兼容性验收 |
| [deployment-verification](deployment-verification.md) | 构建/运行/配置/监控或本地部署验收 |
| [documentation-sync](documentation-sync.md) | 实现/规范/架构/部署变化需文档同步 |

[机器索引](index.json)供任务包校验。当前设计变更使用纯静态design-verify，不触发业务构建/扫描/服务。

