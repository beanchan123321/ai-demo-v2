---
id: SPEC-DOCKER
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: devops_engineer
---

# Docker 规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

镜像构建、运行身份、资源与镜像安全。触发：Dockerfile/镜像或容器运行变更。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：ops/docker/Dockerfile、jar、基础镜像与部署约束。

输出：镜像构建记录、身份/资源检查与扫描结果。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOCKER-01 | MUST | 构建上下文最小且.dockerignore排除凭证/仓库/产物冗余 | 实际context无敏感文件 |
| SPEC-DOCKER-02 | MUST | 基础镜像来源可信、版本可追溯；digest锁定作为待审改进，当前mutable tag列缺口 | 记录tag/digest与更新策略 |
| SPEC-DOCKER-03 | MUST | 运行使用非root和最小文件权限，若当前未配置则报告差距 | 实际镜像User与启动权限检查 |
| SPEC-DOCKER-04 | MUST | 只复制需要的可执行jar，构建与运行依赖分离，启动支持信号传播 | java -jar与SIGTERM退出验证 |
| SPEC-DOCKER-05 | MUST | 健康与就绪检查区分启动过程，当前无HEALTHCHECK必须披露 | 健康行为及配置真实存在 |
| SPEC-DOCKER-06 | MUST | CPU/内存/文件系统/网络按环境限制，敏感配置从运行时注入 | 运行参数与权限核验 |
| SPEC-DOCKER-07 | MUST | Trivy仅镜像门禁CRITICAL,HIGH ignore-unfixed，记录真实digest与漏洞库 | 扫描覆盖和退出码 |
| SPEC-DOCKER-08 | MUST | 构建/运行/扫描分开报告；Docker CLI存在不证明daemon和镜像可用 | 每阶段实际证据 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 检查Dockerfile、上下文、jar和daemon前提
3. 在授权本地构建/运行，验证身份、健康、停止与资源
4. 扫描同digest镜像并记录现有缺口和待批准改进
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

当前Dockerfile为root且无HEALTHCHECK不自动改生产；缺daemon/扫描器标BLOCKED。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

报告精确指出eclipse-temurin:25-jre标签可变、User未设且无HEALTHCHECK，提出最小改进供评审，未构建不写成功。

### 异常或反例

docker --version返回0就称镜像安全，或镜像扫描通过但运行的是另一tag。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：构建产物、镜像身份、健康/停止、资源与扫描对应同版本，全部未满足项明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/deployment/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





