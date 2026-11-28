---
id: STD-DATABASE
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: solution_architect
---

# 数据库领域总则

## 1. 目的和适用范围

MySQL8.4 / MyBatis / 数据模型与迁移。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 表结构设计 | `docs/standards/database/database-design.md` | 命名主键租户隔离与精度 |
| DBA 运维 | `docs/standards/database/dba-operations.md` | utf8mb4 主键策略与大字段 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DATABASE-DESIGN-01 | 表/字段沿用现有命名，声明主键、非空、默认、字符集/排序规则和注释 | DDL与字典逐字段核对 |
| SPEC-DATABASE-DESIGN-02 | 租户数据含可信tenant_id，唯一约束和查询索引纳入隔离条件 | 跨租户同标识与越权查询测试 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [数据库规范](database-design.md)：8条规则，solution_architect，architecture-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：业务唯一键与重复写入 AC 配套；迁移说明同时列 count 和唯一约束核对，不把 DDL 文件存在视为已执行。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（索引 / DDL / 幂等）

```sql
-- ✅ 推荐：规范命名 + 覆盖查询索引 + 幂等唯一约束
CREATE TABLE kb_doc (
  id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  space_id BIGINT UNSIGNED NOT NULL,
  title VARCHAR(200) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_space_title (space_id, title),
  KEY idx_space_created (space_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

```sql
-- ❌ 禁止：深分页无界 + 缺唯一约束导致重复写入
SELECT * FROM kb_doc ORDER BY id LIMIT 100000, 20;
```

## 8. 工具、验证和证据

只读评审 SQL + 授权测试库集成验证，记录目标归属和实际执行器。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


