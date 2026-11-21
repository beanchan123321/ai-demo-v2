---
topic: BI 数据集约定与创建机制
conclusion: 参数化 SQL 数据集靠字段回退读取与系统注入参数；Doris 丢子查询内无 LIMIT 的 ORDER BY，空窗口除零返回 NULL 不报错。
source: home-stat-datasets.md
last_verified: 2026-10-22
class: mixed
---

## 现状
首页驾驶舱 54+ 个参数化 SQL 数据集（6 指标 × 9 变体 + 月度/日粒度/故障/巡检/会议时长/占比等追加系列）的命名、参数与口径约定（1.29 环境建立）。

## 根因（机制坑）
- 创建/更新时字段提取直接执行 SQL+LIMIT 0 且不走参数注入 → 带 ${param} 的 SQL 必报语法错 → 必须回退读 info.fields 数组（displayName/dataType，BIGINT→q，VARCHAR→d）；前端 UI 从不传 fields，现有带参数数据集的字段都是先建后改参数留下的。
- 分组内列表按 create_time DESC 排序，"排到指定位置"只能改写 create_time；分组树排序是 ORDER BY level, name（与创建时间无关）。
- Doris 丢子查询内无 LIMIT 的 ORDER BY：preview/chart/data 包裹 SELECT * FROM (sql) 后乱序，SQL 末尾必须 ORDER BY ... LIMIT 100000 保序。
- 空窗口 COUNT(*)=0 时 Doris 除零返回 NULL 不报错，占比单行仍在。
- 系统注入参数的数据集在公开分享页（无用户身份）会失败。

## 结论
- 命名约定：首页统计-{指标}-{全量|自己单位|自己单位及下级单位}-{7天|30天|全量}；输出固定三列 stat_name(VARCHAR)/stat_value(BIGINT)/stat_unit(VARCHAR) 单行返回，供指标卡绑定。
- 参数模式：时间=fixed 数值参数 days（SQL 用 >= DATE_SUB(NOW(), INTERVAL ${days} DAY)，全量变体无时间参数无条件）；单位=系统注入 orgId（CURRENT_USER_DEPT）/ orgIds（CURRENT_DEPT_AND_CHILDREN，注入为不带引号数值列表）。
- 指标口径要点：会议类型用会议表的会议类型名（勿用平台分类）；巡检经 sys_dept_cdc_data 按 org_name 匹配（99.2%）；故障按设备类型三路 OR-EXISTS 分派（TERMINAL 走 dm_terminal_info，MCU/PLATFORM 走 org_name JOIN）；会议时长=TIMESTAMPDIFF(MINUTE, actual_start_time, COALESCE(actual_end_time, NOW()))；会议"属于自己"的口径用会议室关联（mt_meeting_room_ref_cdc_data.room_org_id 100% 有值）。
- 直连调试：9087 免鉴权可建/预览；带系统参数预览加请求头 X-User-Id: 1。

## 复用条件
- 约定与机制坑适用于 v2 BI/数据集模块设计；分组 ID、种子数据边界（会议/故障数据止于 2026-10-15 等）为环境快照，使用前重新核实。
