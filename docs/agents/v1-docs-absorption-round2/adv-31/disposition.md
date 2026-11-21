# ADV-31 逐份判定：v1 SECOPS 威胁建模流程与模板

- 日期：2026-11-21；执行单元：/root/adv31_secops_threatmodel；execution_mode：STANDARD；输入源逐份抽读，条款清点 3 条（SOP-01/02/03）+ 1 份配套模板。
- v1 输入源对应关系：docs/17-delivery-and-enablement/ 分区无独立 SECOPS 子目录，第一轮 README 所指「SECOPS」对应实际文件 SECOPS_AND_THREAT_MODELING.md（文档码 SOP，v1.0，2026-11-18）；其 SOP-01 准入条款引用 docs/templates/THREAT_MODELING_TEMPLATE.md，随本单一并复核。该分区另两份（FIELD_DELIVERY_AND_PRIVATE_DEPLOY、TECHNICAL_WRITING_AND_API_DOCS）不在本单范围。

## 1. 逐份判定汇总

| 判定 | 份数 | 文件 |
| --- | --- | --- |
| 吸收（提案 SC） | 1 | SECOPS_AND_THREAT_MODELING.md（SOP-01/02/03 三条全部吸收，含条款级部分吸收标注） |
| 模板迁移建议（评估，不直接落） | 1 | THREAT_MODELING_TEMPLATE.md → 建议经 Bean 批准后搬入 docs/templates/ |
| 仍参考 | 0 | — |
| 不迁移 | 0 | —（环境绑定以条款级剥离标注，无整份不迁移） |

汇总口径：SOP 3 条全部进入 DRAFT 提案 ADV-31-SC-001（docs/agents/v1-docs-absorption-round2/adv-31/ADV-31-SC-001-security-governance.md）；其中 SOP-02 部分吸收（送测交付性检查与 SPEC-PROJECT-SECURITY-16 重复，不重复立条）；模板单独给出迁移建议（见第 4 节）。

## 2. 逐份判定明细

### SECOPS_AND_THREAT_MODELING.md（SOP-01~03，3 条）

判定：吸收 → 提案 SPEC-SECURITY-GOVERNANCE-01~03。理由：v2 security 域七份细则覆盖了「怎么防」（编码红线、权限、数据、依赖、测试、项目运行安全），但缺三个跨规范的过程性治理规则：①设计期 STRIDE 威胁建模准入及其触发条件；②漏洞从发现到关闭的分级 SLA 与临时豁免时限；③凭据泄露应急与周期轮换台账。这三条正是 security-audit workflow 第 4/5 步（分诊、例外统一审）目前缺少的可判定规则支撑，属真实增量。

| 来源条款 | 内容要点 | 去向 |
| --- | --- | --- |
| SOP-01 | STRIDE 威胁建模准入（触发条件 + 六维审查问题） | 吸收 → SGO-01（EasyVQD、admin 后台等 v1 实例问题剥离，六维保留为最小审查清单） |
| SOP-02 | 漏洞分级响应 SLA（P0 24h / P1 7d / P2 30d / P3 迭代 + 无修复版本时缓解豁免） | 部分吸收 → SGO-02（与 SPEC-PROJECT-SECURITY-16 重叠的「渗透送测逐项自查」不重复立条；SLA 表与豁免时限全部保留） |
| SOP-03 | 凭据泄露四步应急 + 周期轮换台账 | 吸收 → SGO-03（v1「待轮换 4 组口令」环境待办剥离；git filter-repo 强制同步改写为 v2 授权边界内执行） |

### THREAT_MODELING_TEMPLATE.md（v1 配套模板）

判定：模板迁移建议（见第 4 节）。模板本身是 SOP-01 的执行表单，三段结构（评审对象与数据流边界 → STRIDE 六维排查表 → 残余风险与放行结论）与提案 SGO-01 的核验方法直接配套；不作为规范条款吸收，走执行资产路径。

## 3. 与已生效安全规范的增量边界对照

对照范围：docs/standards/security/ 全部 7 份 APPROVED 细则，逐份核对。

| v2 已生效规范 | 交叠点 | 增量边界结论 |
| --- | --- | --- |
| SPEC-CODE-SECURITY（15 条） | SOP-01 六维问题中的出参剥离/异常隐藏/限流/越权等在 01/06/07/09/10/11/14 有实现级红线；SOP-02 发现渠道中的凭据字面量对应 01 | 六维问题清单降级为 SGO-01 的「审查问题示例」，只作建模提示不复述红线；规范正文交叉引用，冲突取更严者 |
| SPEC-PROJECT-SECURITY（16 条） | SOP-02 漏洞来源含渗透送测；SOP-03 覆盖数据库/Redis/Nacos 等中间件凭据 | 送测逐项自查已由 PROJECT-SECURITY-16 覆盖，不重复立条（SOP-02 仅保留发现渠道枚举）；SGO-03 轮换台账覆盖全部环境高权限凭据，与 PROJECT-SECURITY-14/15 互补不重叠 |
| SPEC-SECURE-DEVELOPMENT（8 条） | 08 要求限流/超时/资源预算控制 DoS；05~07 AI 提示注入/工具越权 | SGO-01 触发条件新增「AI 能力或提示词管线变更」触发建模，补 AI 攻击面的设计期动作；六维问题示例含对应提示 |
| SPEC-AUTHORIZATION（8 条） | SOP-01 E 维的按钮级二次校验、读写分离、三权互斥对应 01~05 | E 维问题示例仅引用不扩展；建模触发条件「变更鉴权/授权机制」保留 |
| SPEC-DATA-SECURITY（8 条） | SOP-01 I 维的凭据出参、日志泄露对应 03/04/08 | 同 CODE-SECURITY 处理：只引用不复述 |
| SPEC-DEPENDENCY-SECURITY（8 条） | SOP-02 发现渠道 Semgrep/Trivy/SBOM 与 02~05 对应 | SGO-02 保留「按扫描器输出分级响应」的通用口径，不绑定 v2 尚未接线的工具链阶段状态 |
| SPEC-SECURITY-TESTING（8 条） | SOP-02 P0~P3 定级与 06 定级要求对应 | SGO-02 补的增量是「发现→响应时限→关闭」的处置 SLA 与临时豁免期限，08 只约束测试证据不约束修复时限，无重复 |

结论：SOP 三条均为 v2 空白（过程性治理 vs 已生效规范的操作性红线），SOP-02 存在约 20% 内容重复（送测自查），已在提案中收窄为发现渠道枚举。三份已生效规范正文零修改。

## 4. 威胁建模模板迁移建议

结论：建议迁移，经 Bean 批准后搬入 docs/templates/THREAT-MODELING-TEMPLATE.md（建议改用 v2 的全大写连字符命名风格；原 v1 文件保持只读）。理由：

1. 模板是 SOP-01 准入条款的直接执行表单：SGO-01 核验方法要求建模评审记录存在，若无统一表单，各任务自造格式将导致证据不可比、复核不可判。
2. 三段结构完整且与 v2 流程兼容：评审对象与数据流边界（信任边界变化、敏感资产、评审人）→ STRIDE 六维排查（威胁场景、缓解措施、对应条款、验证方式）→ 残余风险与放行结论（接受人、通过/复审二态），无 v1 专有字段。
3. ADV-34（templates 12 份迁移评估）已把模板类资产列为「可经批准后搬入 docs/templates」的候选类型，本单先行给出本模板的具体评估，避免与该单结论冲突：本单只评估本模板，不改变 ADV-34 对其余 11 份的判定口径。

本地化改写要点（批准落地时执行）：

- 剥离 v1 环境绑定：表头示例「新增 easyvqd → video-detection-service 回调入口」改为通用示例（如「新增外部系统回调入口」）；「对应权威条款」列的 v1 条款码（COD-AUTH/PRJ-CRYPT/MON-02/API-05/DGO-02/DB-06/SLO-04/NET-02/RBP-01~03）替换为 v2 规范引用（SPEC-CODE-SECURITY/SPEC-PROJECT-SECURITY/SPEC-AUTHORIZATION/SPEC-DATA-SECURITY 等，具体到规则 ID 留给使用者按任务映射）。
- 模板适用行改为引用 v2 规范规则 ID（SGO-01 批准生效后引用 SPEC-SECURITY-GOVERNANCE-01；批准前以「提案 ADV-31-SC-001」描述性引用，避免死链）。
- 评审对象与数据流边界表增加「涉及 AI 能力/提示词管线」提示行（对齐 SGO-01 触发条件新增的 AI 变更触发）。
- 放行结论保持「通过 / 补齐缓解措施后复审」二态，残余风险接受人明确为用户/安全负责人拍板，与 CONTRACT §5 例外批准口径一致。

## 5. 自测记录

- 命令：py -3 .agents/tools/verify_agents.py（只读校验，输出为 JSON 摘要）。
- 结果：status=PASS；checks=1593，failed=0，failures=[]；退出码 0（2026-11-21 本单写入 adv-31/ 三份产物后执行；报告同时落 .artifacts/agent-system/design-validation.json）

## 6. 未决点

1. 提案编号 ADV-31-SC-001 为本单暂定编号，最终登记由主控统一去重。
2. SGO-02 的 SLA 数值（24h/7d/30d）沿用 v1 口径作为推荐默认值写入候选正文；正式生效前需域 owner 与 Bean 确认是否按 v2 阶段调整为更宽松的起步值。
3. 模板文件名与落地方式（直接搬入或按 v2 模板规范重写后入库）由 ADV-34 归口与 Bean 批准决定；本单建议以「重写后入库」为优先路径。
4. SOP-03 仓库历史清理句的授权边界改写（见 context.md 未决点 2）需 Bean 或主控复核措辞。
