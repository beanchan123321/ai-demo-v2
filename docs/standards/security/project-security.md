---
id: SPEC-PROJECT-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 项目安全规范

规划对象：Security；来源：v1《项目安全规范》与国网安全规范符合性评审 344 条（系统级/部署级/流程级），经 Bean 明确批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。代码级条款见 SPEC-CODE-SECURITY；两份规范与既有 security 领域规范冲突取更严者。

## 1. 目的和适用范围

适用全部部署形态与运维操作：账号口令、访问控制、会话、网络暴露面、加密、审计、外部接口、中间件基线、个人信息、可靠性、配置安全与渗透验收。触发：服务上线、账号权限变更、中间件接入、渗透送测、配置调整。责任单元：security_engineer；协作：devops_engineer、java_developer。

输入：部署拓扑、账号权限矩阵、中间件清单、送测申请。

输出：权限矩阵、端口暴露面清单、审计覆盖表、渗透自查记录、等保与豁免材料。

## 2. 适用技术栈与事实源

MySQL 8.4.8、Redis 7.4、Nacos 3.1.1、RocketMQ 5.3.4、Elasticsearch 9.4.2、Doris（后期）、Docker Compose（AGENTS.md 基线）。v1 的具体端口数值与节点地址不迁移，端口收敛原则保留；实例参数在 v2 部署落地时按本规范第 4 节基线固化为配置文件并登记。

## 3. 设计原则

最小权限与职责分离；默认拒绝；管理面仅内网；凭据只进环境变量；例外必须书面登记带补偿控制与期限。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-PROJECT-SECURITY-01 | P0 | 数据库最小权限按库拆分，业务账号仅 DML，DDL 独立运维账号审批执行，禁 ALL 权限业务账号 | 账号权限矩阵审查 |
| SPEC-PROJECT-SECURITY-02 | P1 | 数据库账号五类制：管理/业务/只读/抽取/监控，命名规范统一，禁预置弱口令，口令策略与轮换强制 | 账号清单与口令策略核验 |
| SPEC-PROJECT-SECURITY-03 | P0 | 访问控制 fail-closed，下游敏感写接口必须服务内校验，不同主体权限与数据隔离无横向纵向越权 | 越权测试与权限矩阵走查 |
| SPEC-PROJECT-SECURITY-04 | P1 | 三权分立内置角色互斥，敏感操作二次鉴别，超管配置化禁代码硬编码 | 角色互斥矩阵与敏感操作用例 |
| SPEC-PROJECT-SECURITY-05 | P1 | 会话空闲超时服务端兜底，注销令牌拉黑，并发会话限制，关键业务抗重放（时间戳加随机数去重窗口） | 会话与重放用例核验 |
| SPEC-PROJECT-SECURITY-06 | P0 | 高危无关端口不开放，业务访问统一收敛，管理后台仅内网可达，禁默认管理路径暴露 | 端口扫描与暴露面清单 |
| SPEC-PROJECT-SECURITY-07 | P1 | actuator 与运维端点收敛，健康端点不暴露细节，新增对外路由同步白名单与审计 | 路由白名单审查与端点测试 |
| SPEC-PROJECT-SECURITY-08 | P1 | 全链路传输 TLS1.2 加国密，应用层国密加密保持，内部调用演进 mTLS 或国密，存储加密与密钥管理 fail-fast | 加密链路核验与密钥配置审查 |
| SPEC-PROJECT-SECURITY-09 | P1 | 审计覆盖系统级与业务级事件，写操作必须审计，留存不少于 6 个月加定期备份加哈希链防篡改 | 审计覆盖表与留存抽查 |
| SPEC-PROJECT-SECURITY-10 | P0 | 服务间与设备接入唯一标识加身份鉴别，内部调用带内部令牌或签名（时间戳随机数防重放），新增内部端点默认拒绝匿名 | 接口鉴权测试 |
| SPEC-PROJECT-SECURITY-11 | P1 | 中间件禁默认口令与未授权访问（Redis/ES/MongoDB/Doris/Nacos/RocketMQ/MinIO），实例参数按基线固化（连接积压、刷脏、锁等待、时区显式） | 组件认证测试与参数基线核对 |
| SPEC-PROJECT-SECURITY-12 | P1 | 个人信息最小采集、明示同意、访问限制、去标识化展示、导出脱敏加审计 | PII 用例与导出审查 |
| SPEC-PROJECT-SECURITY-13 | P1 | 输入校验与可靠性：格式长度校验加显式上限，错误输入不崩溃不丢数据，判空与默认分支完整 | 边界用例与稳定性压测 |
| SPEC-PROJECT-SECURITY-14 | P1 | 配置安全：配置不承载生产密钥，安全开关重启生效并在发布单标注，敏感数据出站位置清单化保护 | 配置审查与出站清单核对 |
| SPEC-PROJECT-SECURITY-15 | P2 | 生产部署前删除演示账号与种子数据，账号生命周期管理（长期/临时、休眠、注销状态机） | 部署检查单与账号状态核验 |
| SPEC-PROJECT-SECURITY-16 | P1 | 渗透送测按基线自查：端口收敛、后台地址、HTTP 方法、目录遍历、弱口令、验证码、明文传输、失败锁定、会话重放、Cookie、注销失效、越权、注入、XSS、上传、包含、敏感信息、响应篡改、改密逻辑、未授权访问、密码出参、用户枚举、XFF、重定向、XXE、CORS、CSRF、工具扫描；不适用项保留技术栈理由 | 渗透自查表逐项留痕 |

## 5. 实施步骤与推荐做法

1. 部署前过权限矩阵、端口暴露面、中间件认证三项清单。
2. 中间件接入同步实例参数固化与认证核验，不做裸默认部署。
3. 渗透送测前按第 16 条逐项自查，不适用保留理由，防止送测争议。
4. 审计与留存策略随首个数据面服务落地，演练恢复一次。

## 6. 禁止事项、失败及例外

禁止 ALL 权限业务账号；禁止默认口令上线；禁止管理面公网暴露；禁止配置文件承载生产密钥；禁止未登记例外上线；禁止以「前端已隐藏」替代服务端剥离。例外记录规则 ID、理由、范围、补偿控制、期限与用户批准来源，记入等保或评审材料，过期复审。

## 7. 实施示例与反例

正常：业务账号按模块拆分仅 DML；管理面 ClusterIP 加内网访问；渗透送测附自查表；演示账号发布前删除。

反例：监控账号直接用 root；Redis 无密码；Nacos Console 公网可达；审计日志只留 7 天；越权仅靠网关拦截。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、agent-system。部署评审与渗透自查证据入 .artifacts/agent-system/<task>/project-security/。可判定验收：账号/端口/审计/中间件四清单齐备，渗透自查逐项留痕，例外均有批准与期限。

Workflow：docs/workflows/security-audit.md。命令 ID：tool-probe、system-verify。

## 9. 版本、评审及维护

1.0.0 · 2026-11-21 · APPROVED · Bean 批准 v1 安全资产并入 v2（本会话明确指示，含 Excel 源文件同步）；批准记录见 docs/agents/approvals/ADV-12-approved.json。源文件 docs/security/gw-sec-compliance-matrix.xlsx 为评审底稿原始对照。后续实质修改产生新 DRAFT 版本。关联领域总则：docs/standards/security/STANDARD.md；运维细则见 SPEC-OBSERVABILITY-OPERATIONS 与 SPEC-DBA-OPERATIONS，部署执行见 SPEC-DEPLOYMENT 与 SPEC-ENVIRONMENT-CONFIG。
