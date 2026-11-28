---
id: SPEC-DEPENDENCY-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: security_engineer
---

# 依赖安全规范

规划对象：Security；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Java/npm及镜像依赖漏洞、许可证和供应链。触发：依赖变更、构建或安全检查。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：POM/lockfile、SBOM、镜像和正式门禁。

输出：版本/SBOM、扫描结果、分诊与例外。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DEPENDENCY-SECURITY-01 | MUST | 依赖来源和版本锁定可查，Java根POM统一，npm沿用lockfile | 清单与解析版本对应 |
| SPEC-DEPENDENCY-SECURITY-02 | MUST | PR依赖扫描用Snyk/high，镜像用Trivy/critical,high ignore-unfixed | 遵守D-02不重复PR扫描 |
| SPEC-DEPENDENCY-SECURITY-03 | MUST | 生成真实CycloneDX SBOM并绑定构建摘要，缺产物不能报已生成 | target/bom.json存在且组件可解析 |
| SPEC-DEPENDENCY-SECURITY-04 | MUST | 扫描器版本、漏洞库时间、范围、退出码与原始JSON保留 | 扫描成功不等于无漏洞 |
| SPEC-DEPENDENCY-SECURITY-05 | MUST | 漏洞去重按组件/版本/漏洞ID，结合可达性和修复版本分诊 | 误报证据和影响说明 |
| SPEC-DEPENDENCY-SECURITY-06 | MUST | 许可证与分发限制逐依赖核验，未知许可标未确认 | 不把工具安装当许可审批 |
| SPEC-DEPENDENCY-SECURITY-07 | MUST | 修复升级验证兼容/回退，不无授权更换技术栈或根基线 | 批准与回归结果 |
| SPEC-DEPENDENCY-SECURITY-08 | MUST | 豁免有漏洞ID、理由、补偿、责任人、到期和批准，不全局忽略 | 过期豁免可发现 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对锁定依赖、SBOM和扫描前提
3. 运行实际可用扫描器并分诊高风险结果
4. 提交最小修复或有期限例外，验证兼容和剩余风险
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

当前缺Snyk/Trivy等工具标BLOCKED，不用简单正则报告替代依赖安全扫描。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

mvn verify实际生成SBOM；Snyk本地缺失记录BLOCKED，CI有配置也不代表本轮扫描已运行。

### 异常或反例

npm install成功或SBOM存在就报告“依赖无高危漏洞”。

## 8. 验证、工具和交付验收

适用工具：repository、gitleaks、semgrep、snyk、trivy、maven、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify、tool-probe。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：实际依赖、扫描覆盖、漏洞分诊和许可状态可查；缺工具和未核验项明确。

证据目录：.artifacts/agent-system/<task>/dependency-security/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/security-audit.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/security/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





