# 任务上下文：LOCAL-20261123-ONES-FIGMA

goal：把 Bean 2026-11-23 三条指令固化为全 Agent 共享治理口径——①有工作必有 ONES 任务（ONES-first 全员义务既有 TM-10/11 保持）；②需求类变更建/挂需求单（WQ4M52L8，父单=ADV-2）并维护需求迭代记录（TM-12）；③测试/评审/验收验出 bug 建/挂缺陷单（AAHyEVgz）监管修复闭环（TM-13）；④全员可读 ONES 与 Figma（fileKey=HMQcM06vmEIs2vjctF2Hjo，编辑仍限 Design/Frontend 写域），context 快照记录实际用到的工单与节点。

## 输入摘要

- Bean 原话（两条，见任务包 source_quote）；授权依据=用户指令即授权（CONTRACT 决策权约定）。
- 现状核实：TM-10/11 已在 SPEC-TASK-MANAGEMENT 1.4.0；TOML 残留「挂到对应单元模块」旧口径（与 2026-11-22 模块方案修订冲突）；PM 交付清单无迭代记录；AI Test 手册无缺陷单动作；figma 仅 3 单元注册；ONES MCP 本会话未挂载（who_am_i/工具不可达）→LOCAL 兜底。
- 执行顺序确认：规范规则（TM-12/13）→ 契约/AGENTS/SHARED-CONTEXT 锚点 → TOML/runbook 同步 → Workflow 注入 → 校验器/catalog/index/批准记录哈希轮换 → verify 全绿 → memory 收口 → git 提交推送（常态授权）。

## 改动范围

见任务包 scope.write（42 个治理资产 + 4 个任务/记录文件）；写域例外 ROUTE-03 已记录（docs/workflows 与 catalog/index 无归属单元，主控统一落盘）。

## 本轮适用验证

- py -3 .agents/tools/verify_agents.py（AC-ONF-5，基线全绿 + 规则数 641）
- JSON/TOML 解析与链接检查由校验器内置覆盖

## ONES 落单（2026-11-23 实测）

- ONES MCP 本会话实际可用：who_am_i 返回 BeanChan（3st1jtGm），与前一轮「未挂载」判断不符，已按真实可用通道重验。
- 需求单 ADV-91（WQ4M52L8，父单=ADV-2）：全流程 ONES 监管与全员 Figma 读取治理需求（TM-12/TM-13）。
- 执行任务 ADV-92（FHBxTbRR，父单=ADV-1）：TM-12/TM-13 治理资产落盘与校验收口，已流转进行中。
- 两张单均显式受托人 BeanChan（默认创建者本人），建单前 ONESQL 查重无重复。

## 未决点

- ONES 工单已转正为 ADV-91+ADV-92，LOCAL 号保留作兜底对照；ADV-92 完成流转待 git 提交推送后执行。
- 上一线程遗留未提交改动（docs/security、ops、docs/review、docs/testing、docs/README）非本轮范围，提交时精确列文件不动它们。
