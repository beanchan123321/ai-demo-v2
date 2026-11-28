---
id: SPEC-DEPLOYMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: devops_engineer
---

# 部署规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

非生产部署验证、发布计划、回退与验收。触发：本地/测试部署或发布准备。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：制品、环境配置、变更范围、批准和回退方案。

输出：预检、验证报告、发布/回退步骤和证据。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

无部署目标或编排配置标未验证；不得把本地jar运行当生产部署完成。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

本地随机端口启动实际jar，health及prometheus返回200，Newman与Playwright通过后停止该进程；生产未执行。

### 异常或反例

docker compose配置缺失却报告部署完成，或健康失败仍继续发布。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：实际环境和制品可追踪、健康与关键路径通过、回退可操作且生产边界清楚。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/deployment/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





