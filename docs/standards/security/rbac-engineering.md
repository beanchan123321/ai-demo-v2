---
id: SPEC-RBAC-ENGINEERING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 权限工程规范

规划对象：Security；来源：ADV-44-SC-001 §4.3（v1 docs/15-domain-engineering RBAC_AND_DATA_PERMISSION.md RBP v1.0，环境绑定已剥离）。

## 1. 目的和适用范围

认证授权双层校验、权限码唯一事实源、三权互斥与高危操作 step-up 三项权限工程实施红线。触发：新服务权限体系设计、敏感写接口实现、权限模型调整、高危操作入口开发或改造。责任单元：security_engineer；协作：java_developer（服务内二次校验实现）、vue_developer（前端渲染同码）、solution_architect（网关与边界）。

输入：权限模型设计、接口清单、角色矩阵、高危操作清单。输出：双层校验实现、权限码登记、互斥校验与 step-up 配置。

## 2. 适用技术栈与事实源

根 pom.xml、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源；网关层统一认证实现细节引用 SPEC-AUTHORIZATION-02，本规范管实施红线不重复立条。

## 3. 设计原则

纵深防御默认双层，网关校验不是终点；权限码一套事实源，前端渲染与后端校验同码；互斥与 step-up 是配置化红线，不是代码里的一次性 if。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RBAC-ENGINEERING-01 | MUST | 认证授权纵深防御双层校验：网关层剥离外部传入身份头后经统一认证校验并写入可信鉴权头（实现细节引用 SPEC-AUTHORIZATION-02，不重复立条）；所有下游服务敏感写接口必须实施服务内按钮级二次校验或资源归属校验（fail-closed），不得仅依赖网关单层；新建服务上线前必须补齐，存量缺口按活跃清单逐批收敛 | 双层校验走查；新增服务上线前校验齐备性核对 |
| SPEC-RBAC-ENGINEERING-02 | MUST | 权限码唯一事实源：全仓权限以按钮语义权限码为唯一事实源，与前端渲染条件同码，禁止再维护第二套机器接口码；api_path 区分 HTTP 方法与读写边界（读=GET 模块前缀，写=精确端点，删除=POST 精确通配），根治「勾选查看权限即可调写接口」的裸前缀越权面（v1 vqa 双套权限合并事故压缩为一句话注记） | 权限码唯一性核对；api_path 读写边界抽查 |
| SPEC-RBAC-ENGINEERING-03 | MUST | 三权互斥在用户分配角色与角色改绑用户双入口同步校验，禁止单账号同时持有互斥角色（角色集合配置化，禁代码硬编码；红线引用 SPEC-PROJECT-SECURITY-04）；高危操作（重置他人密码、删除用户、修改角色绑定等）启用 step-up 校验时必须强制校验操作人动态码 | 双入口互斥校验代码走查；高危操作 step-up 配置与实测 |

## 5. 实施步骤与推荐做法

1. 新服务上线前按 RBE-01 补齐服务内二次校验；存量缺口按活跃清单逐批收敛。
2. 权限码登记先于接口实现，前端渲染条件与后端校验同码引用。
3. 互斥角色集合配置化，双入口同步校验；高危操作 step-up 动态码强制校验并入验收。

## 6. 禁止事项、失败及例外

禁止以网关单层校验替代服务内二次校验；禁止维护第二套机器接口码；禁止裸前缀 api_path 表达写边界；禁止互斥校验单入口实现；禁止高危操作绕过 step-up；禁止无批准例外。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：新端点按按钮语义权限码登记，前端渲染条件与后端校验同码，api_path 写操作用精确端点；重置他人密码入口强制动态码。

反例：权限码与机器接口码两套并行，勾选查看权限即可调写接口（裸前缀越权面）；互斥校验只在角色分配入口实现，改绑入口漏配。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。双层校验走查、权限码唯一性核对、互斥与 step-up 实测证据入 .artifacts/agent-system/<task>/rbac-engineering/。可判定验收：RBE-01~03 逐条有走查或实测证据；越权负例通过。

Workflow：docs/workflows/security-audit.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 / 2026-11-21 / 初版生效（v1 吸收第二轮，Bean 批准）。批准号 ADV-12-APPROVAL-20261121-R2；来源任务 ADV-44（提案 ADV-44-SC-001）；批准记录见 docs/agents/approvals/ADV-12-approved.json（round2_approval）。

关联：SPEC-AUTHORIZATION-02（网关统一认证）、SPEC-PROJECT-SECURITY-04（三权互斥红线）、SPEC-CODE-SECURITY（授权 fail-closed）。交叉以更严者为准；实质修改按 docs/standards/LIFECYCLE.md 先立新 DRAFT。

