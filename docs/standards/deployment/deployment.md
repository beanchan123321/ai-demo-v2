---
id: SPEC-DEPLOYMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 部署规范

规划对象：DevOps；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

非生产部署验证、发布计划、回退与验收。触发：本地/测试部署或发布准备。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：制品、环境配置、变更范围、批准和回退方案。

输出：预检、验证报告、发布/回退步骤和证据。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DEPLOYMENT-01 | MUST | 明确环境、目标、制品摘要、变更窗口和负责人，生产执行须用户明确授权 | 目标与批准一致 |
| SPEC-DEPLOYMENT-02 | MUST | 部署前检查依赖、端口、磁盘、配置、备份和工具可用 | 预检逐项状态 |
| SPEC-DEPLOYMENT-03 | MUST | 沿用Docker Compose方向，K8s清单留档不演进；当前无Compose不得声称编排通过 | 配置存在且docker compose config有效 |
| SPEC-DEPLOYMENT-04 | MUST | 使用可追溯制品并记录配置摘要，避免latest或临时源替换 | 制品与构建证据一致 |
| SPEC-DEPLOYMENT-05 | MUST | 启动验证包括进程、health200/UP、关键API和指标，启动日志不是业务成功 | 真实请求与日志关联 |
| SPEC-DEPLOYMENT-06 | MUST | 健康失败停止后续流量/阶段，保存日志并按已批准方案回退 | 失败演练与回退条件 |
| SPEC-DEPLOYMENT-07 | MUST | 回退包括应用、配置和数据兼容，数据库回退不默认删数据 | 恢复步骤与不可逆影响评估 |
| SPEC-DEPLOYMENT-08 | MUST | 验证后清理仅本任务进程/临时资源，禁止未授权删除业务数据或infra | 记录进程停止和保留产物 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 完成环境/制品/配置预检并确认授权范围
3. 执行非生产启动与真实健康/API/指标检查
4. 保存报告和恢复条件，生产只交审阅材料等待用户最终操作
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无部署目标或编排配置标未验证；不得把本地jar运行当生产部署完成。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

本地随机端口启动实际jar，health及prometheus返回200，Newman与Playwright通过后停止该进程；生产未执行。

### 异常或反例

docker compose配置缺失却报告部署完成，或健康失败仍继续发布。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、docker、prometheus、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify、docker-config。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：实际环境和制品可追踪、健康与关键路径通过、回退可操作且生产边界清楚。

证据目录：.artifacts/agent-system/<task>/deployment/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/deployment-verification.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/deployment/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





