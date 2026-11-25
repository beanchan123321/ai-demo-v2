---
topic: BI看板移除会议/终端/会议室/MCU组件（ADV-131/132）
conclusion: 编辑器 4 类组件链路是 BiDashboardEditor(工厂/表单/栏位) → ComponentBlock(分支+import) → OverviewBlock 组件文件；删除时三处同删并用 rg 校验 terminal-overview|mcu-overview|meeting-overview|room-overview 零残留。会议看板是 V1 迁移独立页：前端整页+路由+shared API+AdminLayout pure-board 特判，后端 Controller/Service/Mapper/VO/XML 一整套+两份种子 SQL 三条记录（含 role_menu 4、role_permission 10 绑定）+dw-bi-schema 建表段。已初始化的本地库需手工 DELETE 同口径清理（sys_user 库 1+4+10 条），mysqldump 备份后执行。
source: ADV-131/132 会话（主控+vue_dev+java_dev）
last_verified: 2026-11-25
class: experience
---
