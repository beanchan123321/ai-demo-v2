---
id: SPEC-DEPENDENCY-SECURITY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: security_engineer
---

# 依赖安全规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Java/npm及镜像依赖漏洞、许可证和供应链。触发：依赖变更、构建或安全检查。责任单元：security_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：POM/lockfile、SBOM、镜像和正式门禁。

输出：版本/SBOM、扫描结果、分诊与例外。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

当前缺Snyk/Trivy等工具标BLOCKED，不用简单正则报告替代依赖安全扫描。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

mvn verify实际生成SBOM；Snyk本地缺失记录BLOCKED，CI有配置也不代表本轮扫描已运行。

### 异常或反例

npm install成功或SBOM存在就报告“依赖无高危漏洞”。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：实际依赖、扫描覆盖、漏洞分诊和许可状态可查；缺工具和未核验项明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/security/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





