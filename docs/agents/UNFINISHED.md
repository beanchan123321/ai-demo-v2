# 未完成事项与后续优化

本批Agent设计、规划与规范已获批准并配置生效，无待用户再次批准的设计事项。下列为运行能力和交付渠道边界，不阻塞本地设计采用。

| 项目 | 实际状态 | 后续触发与处理 |
| --- | --- | --- |
| 12角色真实业务能力 | NOT_RUN_THIS_ACTIVATION | 将来具体业务任务按需选择角色执行，参照E2E-VALIDATION-PLAN.md的120能力用例；不为覆盖数量启动业务 |
| 新配置实例加载 | NEXT_INSTANTIATION，未声称热加载 | 下一次实际需要创建该自定义Agent时观察描述/手册加载，不以此延迟当前规范生效 |
| 最终文件独立复核 | NOT_RUN | 本轮主控做作者自测；未参与实现者实际读取新文件后才可称独立验收 |
| 工具安装/认证/目标状态 | 使用前按需核实 | 历史观察不代表当前环境；本轮不全量probe |
| 任务包严格类型/未知字段与运行器 | 存在待补防御 | 完整非对象/复杂类型防御、有效目标验证、最终统一输入摘要、资源/缓存覆盖须单独治理实现与正反例；本轮不扩大运行器能力 |
| Sonar后台最终Gate | 原脚本未完整等待 | 对应真实分析的ceTaskId→analysisId→Gate需后续最小修正和真实验证，不只看上传成功 |
| UI/数据库/集成等角色能力 | 缺本轮对应业务任务证据 | 有实际需求/工程/数据/Figma节点及环境时验收；不能用空lint或设计文件代替 |
| 外部文档同步 | 本轮未执行 | Notion仍使用原项目中心；需要同步时基于已批准本地摘要做最小更新，不创建第二中心 |
| Git提交与推送 | add/commit/push 已常态授权（2026-11-22）；merge 需单独确认 | 任务收尾必须精确文件提交并推送 origin/main，保留IDE已有暂存；结果见.artifacts/agent-system/git-commit-result.json及Git历史 |
| 流程复杂度 | 已改为QUICK / STANDARD / FULL三档 | 后续任务按影响面选择模式；不再默认生成完整任务包、全量工具探测或独立验收 |

历史独立报告的具体发现保留在acceptance/ADV-12.md，不能自动认定本轮修复或复验。

## 2026-11-21 路由治理批次遗留（ADV-12-APPROVAL-20261121-ROUTE）

| 项目 | 实际状态 | 后续触发与处理 |
| --- | --- | --- |
| 首次完整委派闭环 | 已完成：tech_writer 执行（LOCAL-ROUTE-EXPWRITE，route-audit 退出0）+ acceptance 独立验收 PASS（docs/agents/acceptance/LOCAL-ROUTE-EXPWRITE.md）；两个 NOT_RUN 清零 | 后续任务按 SPEC-ROUTING-MATRIX 路由 |
| 06-exec-output-channel.md 索引登记 | 未登记（并行线程产物） | 由该线程按经验库约定补登 README 索引 |
| policy_guard.mjs 摘要 | 存在并行线程（ADV-25）在途改动 | 批准记录摘要以其线程提交为准 |
| system-tests 5 项失败 | 本批次前已存在：application.yml 缺失、STD-TESTING/STD-API 版本漂移、draft 防御断言 | 需独立任务修复，不属于路由治理批 |
| Notion/Jira 同步 | NOT_RUN | 需要时按既有口径最小同步 |


