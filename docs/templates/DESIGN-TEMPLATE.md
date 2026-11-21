# 技术设计模板

> **模板适用**：技术方案设计与技术设计评审。复制骨架填充；小改动可精简，但 §3/§5/§6 不得省略。

---

# <功能/改造名称> 技术设计

| 项 | 内容 |
|---|---|
| 设计编号 | <域-YYYYMMDD-序号> |
| 作者 / 日期 | |
| 关联 PRD | <需求编号> |
| 影响分析证据 | <影响分析记录：读 diff 与调用方、影响范围与风险结论（SPEC-CODE-QUALITY-01）> |

## 1. 方案概述

<一段话说清楚做什么、怎么做的核心思路>

## 2. 现状与约束

<现有实现（带 file:line）；架构约束（模块边界与依赖红线，SPEC-SYSTEM-ARCHITECTURE-02/03）；技术栈约束（AGENTS.md 基线）；不可动的东西>

## 3. 方案设计

### 3.1 总体结构

<模块/层次图（ASCII 即可）；新增 vs 复用判定：优先复用既有组件与根 POM 依赖，证明缺口才提出新选型（SPEC-TECHNOLOGY-SELECTION-01/02）>

### 3.2 后端设计

<涉及类/方法/接口签名；分层落位（controller/service/mapper）；事务边界（SPEC-TRANSACTIONS）；异常与日志口径（SPEC-EXCEPTIONS-AND-LOGGING）>

### 3.3 前端设计

<组件树；状态管理；api 封装签名；组件与权限码守卫对齐 SPEC-FRONTEND-COMPONENTS、SPEC-VUE-DEVELOPMENT 与 SPEC-AUTHORIZATION-07>

### 3.4 关键流程时序

<核心链路时序（含失败分支）；数据库、缓存、消息、搜索与 AI 调用分别定义一致性与失败边界（SPEC-SYSTEM-ARCHITECTURE-05）>

## 4. 备选方案对比（如适用）

| 方案 | 优点 | 缺点 | 结论 |
|---|---|---|---|

## 5. 数据库与配置

<DDL/DML 四件套：正向变更 + 回滚 + 全新安装同步 + 共库标注（SPEC-DATABASE-DESIGN 与 SPEC-DBA-OPERATIONS-07/09）；Nacos 配置项定义名称、用途、默认与敏感性（SPEC-ENVIRONMENT-CONFIG-02），敏感值不写仓库（SPEC-ENVIRONMENT-CONFIG-03）>

## 6. 影响范围与兼容性

<修改影响清单；接口兼容性（字段删改、错误码与默认值变更做兼容评估，SPEC-API-DESIGN-08）；既有业务流程影响；权限影响>

## 7. 测试计划

<单测点（SPEC-UNIT-TESTS）；集成/E2E 场景（SPEC-API-TESTS、SPEC-UI-AUTOMATION）；回归范围（SPEC-REGRESSION-TESTING-02）；性能验证点（阈值附单位、样本、时段与环境，SPEC-ACCEPTANCE-CRITERIA-03）>

## 8. 上线方案

<发版顺序与同发约束；SQL 执行顺序；Nacos 变更清单；冒烟点（health 200/UP + 关键 API + 指标，SPEC-DEPLOYMENT-05）；回滚方案（应用 + 配置 + 数据兼容，SPEC-DEPLOYMENT-06/07）>

## 9. 遗留与风险

<不做的事/已知妥协/后续债务登记（注明台账实际载体与条目 ID）>

