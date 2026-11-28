---
id: SPEC-TECHNOLOGY-SELECTION
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: solution_architect
---

# 技术选型规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

新库、工具和架构替代的比较与准入。触发：现有能力不能满足已确认需求。责任单元：solution_architect；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：需求缺口、当前版本/许可证、兼容矩阵。

输出：选型记录、最小验证、成本风险和批准来源。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TECHNOLOGY-SELECTION-01 | MUST | 优先根POM/package和既有工具，证明缺口才提出新选型 | 有复用评估而非偏好陈述 |
| SPEC-TECHNOLOGY-SELECTION-02 | MUST | 比较功能、兼容性、维护、许可证、资源、迁移和回退成本 | 候选用同一评价维度 |
| SPEC-TECHNOLOGY-SELECTION-03 | MUST | 版本从当前项目和官方来源核验，来源无法访问标未核验 | 记录来源日期和实际版本 |
| SPEC-TECHNOLOGY-SELECTION-04 | MUST | 新增Java版本统一properties/dependencyManagement，不在使用处散写 | POM diff无重复版本 |
| SPEC-TECHNOLOGY-SELECTION-05 | MUST | 验证JDK25/Boot4.2.0/AI2.1兼容，不沿用旧教程命令 | 最小POC实际编译运行 |
| SPEC-TECHNOLOGY-SELECTION-06 | MUST | 工具安装、授权、网络和许可证分开检查 | 安装成功不冒充许可批准 |
| SPEC-TECHNOLOGY-SELECTION-07 | MUST | 变更正式技术栈需Bean批准后同步AGENTS/POM与决策 | 批准有可追踪来源 |
| SPEC-TECHNOLOGY-SELECTION-08 | MUST | 选型实验在明确范围运行，不写生产配置或提交凭证 | 产物和环境可复验 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 给出可量化缺口并检查现有能力
3. 按统一矩阵评估候选并做最小真实验证
4. 提交ADR与回退代价，在批准前保留原选择
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无可访问来源或POC失败记录限制；不得将推荐版本直接写成现有基线。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

选型记录指出原生MyBatis已满足查询需求，因此不引入MyBatis-Plus；若确有缺口，列SQL和性能证据提交评审。

### 异常或反例

“行业流行所以升级”且无兼容、许可证或回退证据。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：每个新增选择有需求证据、比较、POC、成本和批准；无新增依赖也有复用结论。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/architecture/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





