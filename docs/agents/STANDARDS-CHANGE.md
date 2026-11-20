# 全员提案、统一审核的规范改进规划

状态APPROVED；适用于所有12个Agent和17个规范领域。任何Agent都可发现并提出任何领域改进，维护责任与提案权分开。此文细化docs/standards/LIFECYCLE.md，本批59份规范已由Bean明确批准；后续变更仍走统一审核。

## 生命周期和责任

DRAFT → REVIEW → APPROVED → DEPRECATED。REVIEW可退回DRAFT。APPROVED实质修改产生新DRAFT版本；原正式版本在替代获批准并完成迁移前继续生效。废弃记录替代ID/版本、原因、影响和迁移期限，不能静默删文件。

| 职责 | 责任 |
| --- | --- |
| 任意发现者 | 在有写权报告目录提出带证据的变更，覆盖任意领域 |
| 主控 | 登记proposal_id，去重，核授权/依赖/冲突，指定唯一整合写者 |
| 领域拥有者 | 核技术和项目适配、整合文本，不可阻止他域提出问题 |
| 受影响执行者 | 后端/前端/测试/设计/安全/部署等按影响审可实施性和成本 |
| 独立复核者 | 检查规则可验证性、反例和迁移证据，不自改实现签通过 |
| Bean/指定审批人 | 决定正式批准、例外和迁移范围；批准来源真实可查 |
| Documentation | 授权后同步目录/版本/Notion导航，保持一个正式入口 |

## 操作步骤

1. 发现者记录触发任务、规则ID/现行版本、真实失败、相关文件/节点及原始证据。先查catalog与历史提案避免重复。
2. 在自身授权报告目录写proposal.md；新增规范按9项要求写完整正文和正反例。没有跨域写权时不直接修改对方目录。
3. 主控建立提案追踪和目录锁，指定领域协调人；涉及多个领域共用一个提案和关联规则，避免互相矛盾的副本。
4. 领域与受影响者审适配、兼容、行为影响、执行成本、工具可用性及正式规则冲突；测试审能否复现、自动化/人工边界。
5. 由独立者检查样例和验证方案。需要运行时验证只在已批准实施范围内做，规划阶段保持NOT_RUN。
6. Bean或指定审批人给明确决定及范围；无回应不等于批准。原规则有缺陷时也不能擅自禁用。
7. 授权整合者更新正文、catalog/index、版本、批准记录和迁移文档；保留旧版。Documentation同步官方Notion原项目，主控核所有受影响任务引用。
8. 在真实任务验证新规则效果；例外必须限范围/期限/责任人并有批准，过期重新评审。

## 可直接使用的提案格式

~~~yaml
proposal_id: ADV-12-SC-001
status: DRAFT
source_agent: java_developer
task_id: ADV-12
standard_id: SPEC-API-DESIGN
current_version: 1.0.0
current_status: REVIEW
problem: 现有错误响应无法明确重复提交的成功与冲突语义
evidence: 本任务真实请求和响应的脱敏路径；未执行时填NOT_RUN
old_text: 从当前规范复制精确条文
proposed_text: 完整新条文及适用边界
impact: 后端异常映射、前端重试、API合同、测试AC
alternatives: 保持兼容字段或版本化迁移，说明成本
verification: 正常/重复/并发/重试请求和明确预期；现有工具/前置
migration: 受影响接口与客户端、顺序、回退
owner_review: 待受影响拥有者与测试审阅
approval: null
~~~

上述为提案示例，不代表项目已有对应业务API，也不生成批准事实。正式记录至少approved_by/approved_at/source/scope、前版本及迁移影响；Agent不得编造这些字段。

## 跨领域实例

Backend可提API错误模型；Frontend可提Figma组件可实现性；AI Test可提AC可自动化性；Code Quality可提Sonar误报；DevOps可提部署文档漂移；Acceptance可提视口与交互阈值冲突。所有提案都走同一登记、协同评审、统一批准流程，无需先把问题塞回“自己的领域”。



## 批准对象与评审失效

正式批准绑定 standard_id、version、精确 file、content_sha256、approved_by、approved_at、source、scope、前版本及迁移影响。提案及评审也记录 reviewed_content_sha256。来源必须指向真实用户决定或指定审批人记录；空值不能填为“默认同意”。

接包同时核范围、状态、摘要和批准凭据。当前59份完整细则已获Bean批准并生效，以批准记录绑定的内容为准。任何正文实质改变、摘要不匹配或范围扩大均使旧评审/批准不适用于新内容，需重新审核，不能仅维持版本号沿用旧签署。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

