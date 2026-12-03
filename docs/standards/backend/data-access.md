---
id: SPEC-DATA-ACCESS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: java_developer
---

# 数据访问规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

原生MyBatis Mapper、SQL和租户数据查询。触发：新增或修改持久化访问。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据模型、访问路径、权限和事务要求。

输出：Mapper/SQL、查询计划和数据边界测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-ACCESS-01 | MUST | 统一原生MyBatis，不混用MyBatis-Plus扩展或自造ORM | POM与import检查 |
| SPEC-DATA-ACCESS-02 | MUST | 值参数使用#{...}绑定，动态表/列/排序仅允许可信白名单；MySQL 模糊查询 `LIKE` 转义符必须写成双反斜杠 `ESCAPE '\\'`（严禁单反斜杠 `ESCAPE '\'` 导致 MySQL 解析为未闭合字符串） | 恶意SQL输入负例与模糊查询 SQL 语法检查 |
| SPEC-DATA-ACCESS-03 | MUST | 查询选择明确字段，分页有上限及稳定排序 | 分页边界/排序重复性测试 |
| SPEC-DATA-ACCESS-04 | MUST | 每次租户资源访问绑定可信tenantId及对象归属，不信任请求传来的归属 | 跨租户读写均拒绝且无副作用 |
| SPEC-DATA-ACCESS-05 | MUST | 避免循环N+1访问，批量操作有分批上限和事务边界 | SQL次数与批量边界检查 |
| SPEC-DATA-ACCESS-06 | MUST | 更新/删除要求精确条件并校验影响行数，乐观并发检测冲突 | 0行/多行/版本冲突测试 |
| SPEC-DATA-ACCESS-07 | MUST | resultMap/类型转换处理空值、精度、时区和枚举未知值 | 数据往返测试 |
| SPEC-DATA-ACCESS-08 | MUST | 数据库连接池、超时和慢查询观测按已批准预算配置 | 超时/连接耗尽与日志脱敏检查 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 分析SQL调用场景、租户和事务
3. 实现参数化Mapper并覆盖边界和并发
4. 在授权库验证计划、行数与测试，保留未运行限制
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无真实数据库不得将mock结果报告为SQL集成通过；禁止去掉租户条件或扩大更新范围。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

SELECT id,title FROM document WHERE tenant_id=#{tenantId} AND id=#{id}，无归属记录返回业务约定错误；表名仅示例。

### 异常或反例

ORDER BY直接拼接用户输入，或UPDATE document SET status=...没有可信WHERE。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：SQL注入、隔离、分页、并发、影响行数和类型映射有对应验证；只用mock明确覆盖局限。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/backend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





