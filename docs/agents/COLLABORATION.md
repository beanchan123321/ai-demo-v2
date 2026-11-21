# Agent 协作关系与冲突处理规划

状态APPROVED。12个执行单元共享工具、规范、项目事实与任务记录；领域划分表达责任，不建立12套封闭流程。下图是可选依赖关系，每次按实际任务选择最少参与者。

~~~mermaid
flowchart LR
    U["Bean 业务目标与批准"] --> M["Main Orchestrator 任务图与证据整合"]
    M --> R["Requirements 可测需求"]
    R --> A["Architecture 方案与合同"]
    R --> D["Design Figma与交互"]
    A --> B["Backend 实现与单测"]
    A --> F["Frontend 页面与状态"]
    D --> F
    B --> T["AI Test 行为与回归"]
    F --> T
    B --> Q["Code Quality 静态检查与复查"]
    F --> Q
    B --> S["Security 攻击面与复测"]
    F --> S
    B --> O["DevOps 本地构建与运行"]
    T --> X["Acceptance 独立验收"]
    Q --> X
    S --> X
    O --> X
    X --> M
    M --> W["Documentation 文档一致性与授权同步"]
    W --> U
    C["共享上下文 工具注册 规范目录 任务包"] -.-> M
    C -.-> T
    C -.-> X
~~~

## 上下游与接口

### 按模式协作

- `QUICK`：主控或单个领域单元直接完成；不启动无关角色，不生成完整交接包。
- `STANDARD`：只选择受影响的实现者和一名必要复核者；交接用精简上下文。
- `FULL`：按图调度依赖、统一写锁、原始证据和独立验收。

模式由主控根据影响范围、可逆性、跨域程度和安全/生产风险决定。

| 单元 | 主要输入 | 明确交付 | 主要接收者 |
| --- | --- | --- | --- |
| Main Orchestrator | 用户目标、约束、真实项目与领域结果 | 任务图/有效包/唯一写者/汇总验收 | 全部需要的角色、Bean |
| Requirements | 目标、已有行为、角色资源 | REQ/状态/故事/AC/未决项 | Architecture、Design、AI Test |
| Architecture | REQ、POM、现有边界 | ADR、API/数据/性能合同与兼容影响 | Backend、Frontend、Security、DevOps |
| Design | REQ、官方Figma、现有组件 | 实际节点、令牌、状态、响应式和交接 | Frontend、AI Test、Acceptance |
| Backend | 合同、任务包、实际源码 | 最小代码/单测/错误与事务验证 | AI Test、Code Quality、Security、DevOps |
| Frontend | Figma/API、实际应用 | 页面/状态/交互/窄屏实现与测试 | AI Test、Code Quality、Acceptance |
| Code Quality | 完整diff、质量决策、原始报告 | 可复现发现、owner修复包、复查 | 实现拥有者、Main、Acceptance |
| AI Test | REQ/AC、合同、可运行实现 | 用例/自动化/正反例/回归/失败证据 | 实现拥有者、Acceptance |
| Security | 数据流、权限、依赖、镜像 | 威胁模型/扫描分诊/攻击复测 | 实现拥有者、DevOps、Acceptance |
| DevOps | 构建产物、环境约束、运行方案 | 本地构建/启动/监控验证/回退说明 | AI Test、Security、Acceptance |
| Documentation | 已证实变化、批准来源、原始证据 | 本地文档与授权官方Notion同步 | 用户和全部执行者 |
| Acceptance | AC、设计、实现与原始结果 | 独立复验、差异、未覆盖、明确结论 | Main、相应修复拥有者 |

## 相近职责的边界

Code Quality根据完整diff和静态结果定位质量风险，源码只读，修复交原拥有者；AI Test拥有测试资产、检查行为；Acceptance不写被验收实现，只独立复查AC和证据。Security的攻击面、扫描工具和高危复测不能由lint通过替代。Architecture协调API/数据库/技术选型，Backend负责实现但可提出合同改进。Design维护设计与令牌，Frontend负责落地但可提交设计不可实现的提案。Documentation核文本事实，不替领域审批。

同一主控可以扮演单个领域执行模式完成小任务；作为实现者后不能自称独立验收。没有独立者可记录NEEDS_REVIEW，不能为了数量启动无交付责任的Agent。

## 写域和锁

1. 任务包派发前，将所有写文件规范化为工作区内真实路径；禁止绝对外部路径、..、glob和受保护文件。Windows大小写/链接/父目录关系按实际解析核对。
2. 先检查角色域、任务具体文件、现有未提交改动归属和当前锁。同目录唯一写者；不同文件但同目录也按当前仓库串行约定处理。
3. 共享src/test/java可能被Backend/AI Test涉及；quality资产可能被DevOps脚本调用；testing规范由Code Quality四份与AI Test六份分责。必须明确到文件，不能以较宽的registry glob取得对方写权。Backend拥有单元测试实现；AI Test默认写授权集成测试与quality资产，单测建议交Backend，扩写需明确文件授权并串行交接。testing领域STANDARD.md由主控指定整合写者维护，领域owner不因此获得其他owner细则写权。
4. AGENTS、POM、package/lock、目录索引、工具注册、Workflow索引和任务schema由主控指定一个集成写者串行整合；本阶段不修改这些运行配置。
5. Figma按fileKey/page/node范围、Notion按page/精确内容片段分别登记远端锁；本地路径权限不授予远端写权。
6. 产生冲突时停新写者、保留差异；主控比较任务必要性，收窄或重排依赖。禁止回滚或覆盖他人改动；交接必须读到新摘要后释放锁。

锁记录拟保存在docs/agents/<task>/ownership.md（task_id/owner/paths/status/acquired/released/交接摘要）。当前--parallel是冲突预检，不是系统级互斥锁或完整安全沙箱；强制锁实现待审核后的实施阶段。

## 所有角色共同改进规范

提案权覆盖全部领域。发现者在自己有写权的报告目录写证据与候选条文，主控登记并指定整合人；领域拥有者、受影响角色和独立者共同审查，Bean统一批准正式规则。领域责任不是提案准入门槛。具体流程见STANDARDS-CHANGE.md。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

### 任务追踪（Jira-first）

13个执行单元全部执行Jira-first：开工前建/挂ADV单据（大型工作Epic+具体任務+父单+显式受托人），开工流转「进行中」，完成流转「完成」；工单key写入任务包/交付记录；离线保留LOCAL号与同步待办（SPEC-TASK-MANAGEMENT-10）。
