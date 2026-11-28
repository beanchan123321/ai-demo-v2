---
id: SPEC-DATA-ACCESS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: java_developer
---

# 数据访问规范

规划对象：Backend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

原生MyBatis Mapper、SQL和租户数据查询。触发：新增或修改持久化访问。责任单元：java_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：数据模型、访问路径、权限和事务要求。

输出：Mapper/SQL、查询计划和数据边界测试。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-ACCESS-01 | MUST | 统一原生MyBatis，不混用MyBatis-Plus扩展或自造ORM | POM与import检查 |
| SPEC-DATA-ACCESS-02 | MUST | 值参数使用#{...}绑定，动态表/列/排序仅允许可信白名单 | 恶意SQL输入负例 |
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

无真实数据库不得将mock结果报告为SQL集成通过；禁止去掉租户条件或扩大更新范围。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

SELECT id,title FROM document WHERE tenant_id=#{tenantId} AND id=#{id}，无归属记录返回业务约定错误；表名仅示例。

### 异常或反例

ORDER BY直接拼接用户输入，或UPDATE document SET status=...没有可信WHERE。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：java-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：SQL注入、隔离、分页、并发、影响行数和类型映射有对应验证；只用mock明确覆盖局限。

证据目录：.artifacts/agent-system/<task>/data-access/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/backend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





