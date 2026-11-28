---
id: SPEC-TYPESCRIPT
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# TypeScript 规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

前端类型、API边界和运行时校验。触发：新增或修改TypeScript。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：已有tsconfig、API契约和组件类型。

输出：类型定义、边界校验和类型检查结果。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-TYPESCRIPT-01 | MUST | 沿用现有tsconfig；新增strict或编译策略须说明兼容影响 | 配置变化有范围评估 |
| SPEC-TYPESCRIPT-02 | MUST | API响应/异常/组件输入显式建模，未知外部数据先用unknown并校验 | 坏响应不能靠断言伪装有效 |
| SPEC-TYPESCRIPT-03 | MUST | 禁止无理由any/@ts-ignore/非空断言，例外最小且有依据 | 每个例外可追踪 |
| SPEC-TYPESCRIPT-04 | MUST | 使用判别联合表达loading/success/error，避免不可能状态 | 分支穷尽性和状态用例 |
| SPEC-TYPESCRIPT-05 | MUST | 业务ID、枚举、时间和空值语义清楚，避免string混用造成越权 | 边界转换和枚举未知测试 |
| SPEC-TYPESCRIPT-06 | MUST | 共享类型来自契约统一维护，不跨层复制并漂移 | 类型字段与接口比对 |
| SPEC-TYPESCRIPT-07 | MUST | 泛型解决实际复用，避免过度抽象/类型体操遮蔽业务 | 使用处与收益明确 |
| SPEC-TYPESCRIPT-08 | MUST | 类型检查必须调用项目真实脚本；当前无tsconfig和typecheck脚本不报通过 | 输出命令与发现范围 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点真实TS配置、已有类型和调用边界
3. 在输入处校验unknown并构建业务类型
4. 运行真实类型检查/构建，补边界负例
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

编译不代表运行时校验，缺工具标BLOCKED；不能添加忽略掩盖契约错误。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

响应用{state:"success",data:Document[]}或{state:"error",error:ApiError}表示，只有成功分支允许访问data。

### 异常或反例

把response as any再直接访问data.items，遇到401 JSON仍进入成功分支。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：外部输入和状态类型可解释，未知值有处理，实际类型检查存在且零错误或明确未运行。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





