# 现有体系检查与12单元评估报告

> 2026-11-22 版本基线已更新（Spring Boot 4.2.0 升级），见 docs/architecture/boot42-upgrade；本文保留 2026-11-20 检查时点记录，版本表述以下方原文为准，不代表当前状态。

检查日期 2026-11-20（Asia/Shanghai）；追踪 ADV-12。检查先于实施，原配置和受保护文件摘要保存在 .artifacts/agent-system/baseline。

## 已核实基线

重构前10个TOML包含 name/description/developer_instructions，官方手册确认当前schema；agents.enabled、max_concurrent_threads_per_session、interrupt_message合法。保留全部标识和有价值的领域约束。5个仓库Skill存在。旧验证脚本80项全部通过，但主要检查名称、Notion链接与守卫示例。

当前单模块JDK25/Spring Boot4.1.2/Spring AI2.0/MyBatis4.0.1；源码仅启动类与PlatformInfo，单测一个；前端只有工具配置，没有Vue页面和build/unit脚本。Failsafe未配置；ArchUnit只有dependencyManagement条目，无实际依赖/架构测试。不能把文档中的“已有红线测试”视为已执行。

## 断点和影响

| 问题 | 证据 | 处理 |
| --- | --- | --- |
| 本地任务包引用不存在的矩阵 | task-contract 与 agent-task-packet 指向 .agents/AGENT-MATRIX.md，原目录没有该文件 | 建立真实矩阵和可执行写域校验 |
| Agent以角色描述为主，工具没有调用/失败/证据契约 | 原TOML与5个Skill | 保留标识，逐个加入手册、工具注册和执行闭环 |
| UI只读，缺Figma实际设计执行条件 | 原ui-ux TOML、Notion矩阵 | 明确授权写入官方文件和回读验证，不凭建议交付 |
| 测试只做IT，IT未配置执行器 | 原测试TOML与POM | 按任务补有效测试；未发现IT不得声称运行 |
| 评审“禁止任何写”又要求写报告 | 原code-reviewer TOML | 源码只读、允许报告/产物，区分修复责任 |
| 守卫没有角色身份，Bash matcher与其他执行器非等价 | policy_guard.mjs | 不虚称完整沙箱，新增负例观察与残余风险记录 |
| 白名单阻断THEORY和Agent配置 | 本轮真实apply_patch拒绝 | 用户手动加入两个精确路径，未由Agent修改Hook |
| 健康用例接受401/404 | 原smoke.spec.js判断status<500 | 真实任务修复为200/UP，加入负例回归 |
| PATH java损坏 | java -version报jre7/jvm.cfg缺失，mvn -v使用JDK25 | 运行验证显式使用JAVA_HOME/java |
| 工具“历史已跑通”不等于本轮可用 | TOOLCHAIN历史记录 | 逐工具实际探测，不编造安装/授权状态 |

## 重复职责与缺口

质量评审、测试与安全交叉但交付不同：评审找可证明源码问题，测试验证行为，安全验证攻击面；共享证据可复用，不能重复引入同类门禁。主控与独立验收缺失，采用执行模式补齐，不新增数量型Agent。规范生命周期、可追踪任务状态和证据运行器原本缺失，本轮补齐。

## 无效配置与未确认项

不存在的矩阵引用已确认无效；MCP注释模板未启用，不能宣称其白名单已强制生效；.codex/hooks.json 的Windows字段和工具实际匹配覆盖需运行负例验证。此处是检查时基线；后续Bean已明确授权Hook机制调整并手动应用，结果见hook-update/manifest.json；config、正式门禁和POM不变。配置加载在新会话核验，不能把文件落盘等同当前角色热加载。


## 批准生效后的逐单元评估

本轮不重新探测业务环境，保留以上为检查时基线。12单元均有配置、18项手册、工具/Skills/Workflow和规范责任；生效内容及语法/引用核验见ACTIVATION-REPORT.md。真实运行能力未全量实测。

| 单元 | 保留价值与补齐责任 | 本次验证 |
| --- | --- | --- |
| Main Orchestrator | 把业务目标转为有边界的任务图，按证据调度、整合并组织最终验收。，4份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Requirements | 把目标转成可执行需求、业务流程、角色权限、边界与验收标准。，4份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Architecture | 基于真实项目设计边界、API、数据与性能方案，控制技术变更。，4份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Design | 在官方Figma完成信息架构、视觉、组件、交互和响应式交付。，7份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Backend | 在既有Java栈实现业务、接口、MyBatis、事务及行为测试。，5份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Frontend | 把已确认设计和接口实现为可用Vue页面、组件、路由与状态。，6份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Code Quality | 定位静态与源码质量风险，生成可复现发现、修复任务并独立复查。，4份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| AI Test | 把AC转成有效用例，实际运行单元/集成/API/UI/回归并复测缺陷。，6份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Security | 在授权范围检查认证、权限、数据、依赖、上传、AI与应用安全并复验。，5份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| DevOps | 核验环境、构建、Docker、非生产运行、监控、备份和回滚可操作性。，5份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Documentation | 让实现、接口、架构、部署、规范和变更记录与真实事实一致且可导航。，4份细则 | 配置与18项手册关联；业务实测NOT_RUN |
| Acceptance | 独立核对功能、UI、Figma、交互、响应式、浏览器和缺陷复测，签证据结论。，5份细则 | 配置与18项手册关联；业务实测NOT_RUN |


