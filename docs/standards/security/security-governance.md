---
id: SPEC-SECURITY-GOVERNANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 安全治理规范

规划对象：Security；来源：v1 docs/17-delivery-and-enablement/SECOPS_AND_THREAT_MODELING.md（SOP-01~03）。v1 环境绑定（外部行业送测口径、EasyVQD 回调、admin 后台、具体中间件与口令待办清单、Git 强制同步操作细节）已剥离；事故与待办背景压缩为一句话注记，只保留可迁移安全工程规则。与既有七份 security 细则冲突取更严者。

## 1. 目的和适用范围

设计期威胁建模准入、漏洞分级处置 SLA、凭据轮换与泄露应急三项过程性治理。触发：新增可部署服务、新增对外/回调接口、接入第三方系统或硬件引擎、新增文件上传/导入/解析或代码执行能力、变更鉴权/授权/加密机制、变更 AI 能力或提示词管线、扫描或渗透发现漏洞、凭据误提交或泄露、高权限凭据到达轮换周期。责任单元：security_engineer；协作：solution_architect（威胁建模评审）、java_developer 与 vue_developer（SLA 内修复）、devops_engineer（凭据轮换执行与应急联动）。

输入：设计评审材料、数据流与信任边界、扫描与渗透发现、凭据台账、泄露事件报告。

输出：威胁建模评审记录、漏洞处置台账、临时豁免登记、凭据轮换台账、泄露应急记录。

## 2. 适用技术栈与事实源

根 pom.xml、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源；扫描与 SBOM 工具链按 docs/quality/TOOLCHAIN.md 接线状态如实报告，未接线阶段人工台账执行并如实记 NOT_RUN。SLA 数值为推荐默认口径，正式生效值以本规范批准版本为准；调整走 STANDARDS-CHANGE。

## 3. 设计原则

威胁建模前置于设计评审，先画信任边界再谈实现；漏洞响应按时限闭环，豁免必须有期限；凭据生命周期全覆盖，泄露响应先止血后取证；过程规则与操作红线分离，交叉处以更严者为准。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-SECURITY-GOVERNANCE-01 | MUST | 第 1 节设计类触发条件命中时，设计评审前完成 STRIDE 威胁建模评审并留档，六维（仿冒/篡改/抵赖/信息泄露/拒绝服务/权限提升）每维至少记录威胁场景、缓解控制、对应 v2 规范规则引用与验证方式，不得留空或写「无风险」；残余风险须有用户/安全负责人明确接受记录，结论仅允许「通过」或「补齐缓解措施后复审」 | 威胁建模评审记录按统一模板齐备性核对 |
| SPEC-SECURITY-GOVERNANCE-02 | MUST | 扫描、渗透、评审发现的安全问题按严重度执行处置 SLA：Critical/P0（RCE、鉴权绕过、注入、硬编码生产密钥、高危可利用 CVE）24 小时内缓解或修复并阻断合入与发版；High/P1（越权、XSS、弱加密、高危组件漏洞）7 个自然日内修复并阻断新特性发版；Medium/P2 30 个自然日内排期修复并登记台账；Low/P3 按迭代收敛不阻断；上游暂无修复版本时评估 WAF/路径封禁/功能开关等可控缓解，书面豁免必须带期限，到期复审，禁止无限期静默放行 | 漏洞台账按发现日期、严重级、动作、关闭或豁免期限逐项核对 |
| SPEC-SECURITY-GOVERNANCE-03 | MUST | 生产与预发环境全部高权限凭据（数据库、缓存、注册与配置中心、SSH、管理后台、加密主密钥）建立轮换台账并按登记周期轮换；发现凭据误提交或泄露立即执行四步应急：①立即吊销或轮换泄露凭据（最高优先级）→ ②核查审计日志确认是否发生未授权访问 → ③按 Git 写操作授权机制完成仓库历史清理与同步 → ④复盘并补充 gitleaks 等凭据扫描拦截规则 | 凭据轮换台账与泄露应急四步留痕核对 |

## 5. 实施步骤与推荐做法

1. 设计评审前按统一模板完成 STRIDE 建模，六维逐维走查并引用既有规范规则 ID，避免重复开条。
2. 漏洞发现统一入台账，定级沿用 SPEC-SECURITY-TESTING-06 口径，处置时限按本规范第 2 条执行。
3. 无修复版本的依赖漏洞优先缓解（封禁路径、关闭功能开关），豁免期限随依赖升级计划设定。
4. 凭据轮换周期按环境敏感度登记（生产短于预发），轮换执行后更新台账并验证业务连接。
5. 泄露事件复盘产出的新拦截规则沉淀为扫描规则候选，走 STANDARDS-CHANGE。

## 6. 禁止事项、失败及例外

禁止跳过威胁建模直接进入实现评审；禁止六维留空或以「无风险」一笔带过；禁止无期限豁免；禁止台账只登记不闭环（无关闭动作、无复审日期）；禁止凭据泄露后先讨论再止血；禁止以「口令未泄露的确证」代替轮换执行。例外记录规则 ID、理由、风险、补偿控制、期限与用户批准来源，未批准维持原规则。

## 7. 实施示例与反例

正常：新增外部回调接口时先出 STRIDE 评审单，E 维引用 SPEC-AUTHORIZATION-03 验证越权负例，残余风险由 Bean 接受留痕；Snyk 扫出高危依赖 7 天内升级并回归；主密钥按台账季度轮换。

反例：威胁建模表全部留空放行；P0 漏洞登记后三周未动；豁免写「视情况延期」无期限；凭据泄露后先复盘再换密钥；轮换台账自建档起从未更新（v1 一句话注记：存在 4 组口令列入待轮换清单长期未闭环）。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、agent-system。威胁建模记录、漏洞台账、豁免登记、凭据轮换台账与应急留痕入 .artifacts/agent-system/<task>/security-governance/。可判定验收：设计类触发均有建模记录或不适说明；漏洞台账逐条有时限闭环或带期限豁免；凭据台账覆盖全部高权限项且在轮换周期内；泄露应急有四步留痕。

Workflow：docs/workflows/security-audit.md。命令 ID：tool-probe、system-verify。

## 9. 版本、评审及维护

1.0.0 / 2026-11-21 / 初版生效（v1 吸收第二轮，Bean 批准）。批准号 ADV-12-APPROVAL-20261121-R2；来源任务 ADV-31（提案 ADV-31-SC-001）；批准记录见 docs/agents/approvals/ADV-12-approved.json（round2_approval）。

来源：v1 docs/17-delivery-and-enablement/SECOPS_AND_THREAT_MODELING.md SOP-01~03（SOP-02 送测自查部分归 SPEC-PROJECT-SECURITY-16 不重复立条；SOP-03 环境待办剥离）。关联：SPEC-CODE-SECURITY（编码红线）、SPEC-PROJECT-SECURITY（运行安全与送测自查）、SPEC-SECURITY-TESTING-05/06/07（发现证据、定级、复测）、SPEC-DEPENDENCY-SECURITY-05/08（分诊与豁免）、SPEC-SECURE-DEVELOPMENT（AI 攻击面）。交叉以更严者为准；SLA 数值调整走 docs/agents/STANDARDS-CHANGE.md；实质修改按 docs/standards/LIFECYCLE.md 先立新 DRAFT。

