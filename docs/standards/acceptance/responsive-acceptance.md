---
id: SPEC-RESPONSIVE-ACCEPTANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: acceptance
---

# 响应式验收规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

跨视口、缩放、方向与浏览器适配独立验收。触发：多端页面交付或布局修复。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：断点矩阵、实际页面、目标浏览器和设备。

输出：视口×状态结果、截图和兼容缺陷。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RESPONSIVE-ACCEPTANCE-01 | MUST | 使用响应式规范矩阵并检查实际断点±1px | 记录CSSpx、DPR、缩放和浏览器版本 |
| SPEC-RESPONSIVE-ACCEPTANCE-02 | MUST | body无非预期横滚，表格滚动限容器且关键操作可达 | scrollWidth/clientWidth及截图 |
| SPEC-RESPONSIVE-ACCEPTANCE-03 | MUST | 核心内容/动作不能因窄屏隐藏或被固定层遮挡 | 同任务跨视口完成 |
| SPEC-RESPONSIVE-ACCEPTANCE-04 | MUST | 文字200%和页面缩放400%按适用验证重排与可读 | 缩放证据与例外理由 |
| SPEC-RESPONSIVE-ACCEPTANCE-05 | MUST | 软键盘、横竖屏、安全区和弹层在约定移动设备验证 | 输入聚焦后任务可完成 |
| SPEC-RESPONSIVE-ACCEPTANCE-06 | MUST | 键盘/触控/无hover场景可操作，目标间距满足规范 | 输入方式逐项检查 |
| SPEC-RESPONSIVE-ACCEPTANCE-07 | MUST | 浏览器兼容仅对实际运行版本判定，模拟设备不等于真机 | 矩阵明确真实/模拟/未测 |
| SPEC-RESPONSIVE-ACCEPTANCE-08 | MUST | 空/长/错误/加载内容都跑矩阵，不只截图首屏 | 内容×状态覆盖 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 确认断点和浏览器/设备矩阵
3. 运行核心任务及缩放/方向/长内容检查
4. 保存每项结果和原始截图，定位缺陷并独立复验
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

无页面/浏览器标BLOCKED，不用空CSS检查或桌面健康API替代。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

375px和断点±1px下完成表单提交，body不横滚；Safari未运行明确未覆盖。

### 异常或反例

只测1440px Chromium就宣称所有移动端和浏览器兼容。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：已约定矩阵每项有结果，溢出/遮挡/操作/缩放缺陷闭环，未测设备明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





