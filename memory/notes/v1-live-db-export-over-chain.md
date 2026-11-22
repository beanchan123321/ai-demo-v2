---
topic: V1 迁移资产获取口径
conclusion: 结构与基础数据一律以 V1 真实库 mysqldump 导出为准，迁移链 SQL 反推仅作交叉验证；Doris 侧数据表由同步自动建，不迁移。
source: ADV-78 dw/bi 迁移批次（主控会话）
last_verified: 2026-11-22
class: pattern
---

## 现状
data-warehouse/data-bi 迁移时，后端单元先按 V1 mysql/migration 迁移链反推终态 DDL，出现命名漂移（dw_seatunnel_job 推成 dw_sea_t*）与漏表（bi_panel_publish_user 在链中无独立 CREATE，真实库存在）。

## 根因
迁移链 130+ 个脚本跨四个月，drop/rename/add 交错，终态重构是脑内模拟；而 ai-mysql 容器（V1 栈 3306）就是终态事实源，一条 mysqldump 即可拿到零漂移产物。

## 结论
- 导出三板斧：--no-data 结构（目标库全量）、--no-create-info 数据（仅目标筛选表）、information_schema 先盘表清单再定导出对象；凭据 docker inspect Config.Env 取，不落盘。
- 元数据表照抄终态即可；菜单/权限种子从 sys_user 库导出后按模块筛选（BI/DW：菜单 850-860、364e15 两行，权限按 api_path /api/bi/**、/api/warehouse/** 与 bi:*/warehouse:* 前缀），INSERT IGNORE 幂等。
- 容器 dump 产出物放 .artifacts/（gitignore），入库版由执行单元按拼接规则重写并标注来源与拍板口径（Doris 表不迁移）。

## 复用条件
任何 V1→V2 结构/种子迁移；迁移链复杂、容器实态可用的场景优先抄库，迁移链只用于核对历史成因。
