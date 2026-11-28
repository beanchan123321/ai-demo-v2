---
id: STD-API
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: solution_architect
---

# 接口领域总则

## 1. 目的和适用范围

HTTP / JSON / 错误与兼容。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 接口契约设计 | `docs/standards/api/api-design.md` | 路径字段类型与状态码契约 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-API-DESIGN-01 | 路径复用现有命名和版本约定，资源与动作语义清楚 | 路由不冲突且方法语义一致 |
| SPEC-API-DESIGN-02 | 请求/响应字段声明类型、长度、必填、空值、时区、枚举和样例 | 契约字段与实现一致 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [API 设计规范](api-design.md)：8条规则，solution_architect，architecture-design

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：GET /actuator/health → HTTP 200，JSON.status=UP；401/404/503/坏 JSON 均为失败。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（响应结构 / 错误码 / 分页）

```json
// ✅ 推荐：统一响应结构 + 有界分页字段
{ "code": 0, "message": "ok", "data": { "list": [], "pageNo": 1, "pageSize": 20, "total": 0 } }
```

```java
// ❌ 禁止：无界分页 + 裸抛错误结构
@GetMapping("/docs")
public List<Doc> list(@RequestParam int pageNo, @RequestParam int pageSize) {
    return docMapper.select(pageNo, pageSize); // pageSize 未做上限校验
}
```

推荐做法：pageSize 上限 100 服务端强制钳制；错误码统一映射到响应 `code`，网关不透传堆栈。

## 8. 工具、验证和证据

health-smoke/health-regression 与 api-smoke，核对状态和字段。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


