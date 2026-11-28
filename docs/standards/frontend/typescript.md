---
id: SPEC-TYPESCRIPT
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# TypeScript 规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

前端类型、API边界和运行时校验。触发：新增或修改TypeScript。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：已有tsconfig、API契约和组件类型。

输出：类型定义、边界校验和类型检查结果。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

编译不代表运行时校验，缺工具标BLOCKED；不能添加忽略掩盖契约错误。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

响应用{state:"success",data:Document[]}或{state:"error",error:ApiError}表示，只有成功分支允许访问data。

### 异常或反例

把response as any再直接访问data.items，遇到401 JSON仍进入成功分支。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-js。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：外部输入和状态类型可解释，未知值有处理，实际类型检查存在且零错误或明确未运行。

证据目录：.artifacts/agent-system/<task>/typescript/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





