 # 数据字典生成器（单一事实源）：从 .artifacts/mysql-export/dict-rows.txt（information_schema 导出）生成 docs/architecture/data/DICTIONARY.md
 # 依据 SPEC-DATA-DICTIONARY（docs/standards/data-warehouse/data-dictionary.md）；治理段（弱引用/数据分级/版本记录/孤儿校验）为统一产出，重生成不得删除
 # 用法：powershell -File scripts/gen-dict-md.ps1   （需先从 mysql 容器导出 dict-rows.txt，见字典尾注）
 # 【静态维护段声明】本脚本只再生 admin 段（表清单/引用关系/列定义/数据质量审计）；DICTIONARY.md 尾部「数据仓与 BI 域字典」章节为静态维护段，
 # dw/bi 表不来自在线导出 dict-rows.txt（来源为 V1 DDL 迁移链），由 data_engineer 按 DDL 变更手工维护，重生成脚本不得删除或改写该段。
 $ErrorActionPreference = 'Stop'
 $root = Split-Path -Parent $PSScriptRoot
 $rows = Import-Csv -Path (Join-Path $root '.artifacts/mysql-export/dict-rows.txt') -Delimiter '|' -Header table,col,type,nullable,key,default,comment,extra -Encoding UTF8
 $desc = @{
   monitor_rule='监控规则（监控域遗留表，v2 admin 四件套未使用，随库保留）'
   sys_config='系统配置（KV，含 Logo 等公开配置）'
   sys_dept='部门（自关联树）'
   sys_menu='菜单（自关联树，目录/菜单两级）'
   sys_message='站内消息（告警/通知，dedup_key 幂等去重）'
   sys_permission='权限点（按钮级 + API 路径授权）'
   sys_role='角色'
   sys_role_group='角色组（部门维度角色集合）'
   sys_role_group_role='角色组-角色关联'
   sys_role_menu='角色-菜单授权'
   sys_role_permission='角色-权限授权'
   sys_scheduler_job_slot='调度任务占位槽（分布式任务互斥）'
   sys_user='用户'
   sys_user_password_history='密码修改历史（防重复密码）'
   sys_user_role='用户-角色关联'
   sys_user_role_group='用户-角色组关联（当前未启用）'
   sys_user_skin_preference='用户皮肤偏好'
 }
 $out = New-Object System.Text.StringBuilder
 [void]$out.AppendLine('# ai-demo-v2 数据字典（admin 平台库）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('> 字典版本：dict-v1.0.0-20261121 · 登记规范：SPEC-DATA-DICTIONARY（docs/standards/data-warehouse/data-dictionary.md）· 管辖：data_engineer。')
 [void]$out.AppendLine('> 来源：v1 生产库导出（MySQL 8.4.8，2026-11-21，ADV-13）；覆盖 admin 平台库 17 表，日志库 sys_user_log 待接入后补登。')
 [void]$out.AppendLine('> v1 全库无 FOREIGN KEY，引用关系为经全量孤儿校验的逻辑外键；v2 初始化包见 ops/mysql/init/。')
 [void]$out.AppendLine('> 重新生成：导出 dict-rows.txt（见尾注）后运行 scripts/gen-dict-md.ps1；治理段由本脚本统一产出。')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 表清单（17 张）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('| 表 | 说明 | 列数 |')
 [void]$out.AppendLine('|---|---|---|')
 foreach ($g in ($rows | Group-Object table | Sort-Object Name)) { [void]$out.AppendLine('| ' + $g.Name + ' | ' + $desc[$g.Name] + ' | ' + $g.Count + ' |') }
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 引用关系（逻辑外键）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('| 子表.列 | 引用目标 | 关系说明 |')
 [void]$out.AppendLine('|---|---|---|')
 $rels = @(
   @('sys_user.department_id','sys_dept.id','用户所属部门，NULL=未分配'),
   @('sys_user_role.user_id','sys_user.id','用户角色授权'),
   @('sys_user_role.role_id','sys_role.id','用户角色授权'),
   @('sys_role.dept_id','sys_dept.id','角色归属部门，NULL=平台级'),
   @('sys_role_menu.role_id','sys_role.id','角色菜单授权'),
   @('sys_role_menu.menu_id','sys_menu.id','角色菜单授权'),
   @('sys_role_permission.role_id','sys_role.id','角色权限授权'),
   @('sys_role_permission.permission_id','sys_permission.id','角色权限授权'),
   @('sys_permission.menu_id','sys_menu.id','权限点挂在哪个菜单，NULL=全局权限'),
   @('sys_menu.parent_id','sys_menu.id','菜单树父节点，0=顶级'),
   @('sys_dept.parent_id','sys_dept.id','部门树父节点，0=顶级'),
   @('sys_role_group.dept_id','sys_dept.id','角色组归属部门，NULL=平台级'),
   @('sys_role_group_role.group_id','sys_role_group.id','组内角色'),
   @('sys_role_group_role.role_id','sys_role.id','组内角色'),
   @('sys_user_role_group.user_id','sys_user.id','用户角色组授权（当前未启用，0 行）'),
   @('sys_user_role_group.group_id','sys_role_group.id','用户角色组授权（当前未启用，0 行）'),
   @('sys_user_skin_preference.user_id','sys_user.id','每用户一条皮肤偏好'),
   @('sys_user_password_history.user_id','sys_user.id','密码历史'),
   @('sys_message.user_id','sys_user.id','消息接收人')
 )
 foreach ($r in $rels) { [void]$out.AppendLine('| ' + $r[0] + ' | ' + $r[1] + ' | ' + $r[2] + ' |') }
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 弱引用（未强约束跨对象引用，SPEC-DATA-DICTIONARY-06）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('| 字段 | 目标对象 | 语义 | 治理方式 |')
 [void]$out.AppendLine('|---|---|---|---|')
 [void]$out.AppendLine('| monitor_rule.datasource_id | v1 BI 域数据源表（admin 库未含该表） | 数据源主键，监控域遗留 | 目标表随监控域迁移评估，纳入 SPEC-DATA-DICTIONARY-07 补强清单 |')
 [void]$out.AppendLine('| monitor_rule.agent_id | v1 监控域 agent 表 | 关联 agent 主键 | 同上，随监控域迁移评估 |')
 [void]$out.AppendLine('| sys_message.ref_type + sys_message.ref_id | ALERT_EVENT 等业务对象（多态引用） | ref_id 语义随 ref_type 决定目标表 | 告警事件表在 v2 落地后登记 ref_type→表映射 |')
 [void]$out.AppendLine('| sys_message.event_id | 重启确认凭证对象 | 重启触发事件 ID（字符串语义关联，非外键） | 字段注释承载语义，随告警域设计补登记 |')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 数据分级标记（SPEC-DATA-SECURITY-01，缺省=内部）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('| 表.列 | 级别 | 说明 |')
 [void]$out.AppendLine('|---|---|---|')
 [void]$out.AppendLine('| sys_user.password | 敏感 | BCrypt 哈希存储，禁止出参 |')
 [void]$out.AppendLine('| sys_user.totp_secret | 敏感 | SM4 加密存储 |')
 [void]$out.AppendLine('| sys_user.username/phone/email | 敏感 | 登录账号与联系方式，出参脱敏 |')
 [void]$out.AppendLine('| sys_user_password_history.password | 敏感 | BCrypt 哈希 |')
 [void]$out.AppendLine('| sys_user.real_name/avatar | 内部 | 个人信息，最小化出参 |')
 [void]$out.AppendLine('| sys_dept.leader/phone/email | 内部 | 联系信息 |')
 [void]$out.AppendLine('| sys_config.config_value（is_public=1 的键） | 公开 | 登录前免鉴权可读 |')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 孤儿校验（SPEC-DATA-DICTIONARY-03）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('上表 19 条逻辑外键于 2026-11-21（ADV-13）经全量孤儿校验；校验 SQL 模板见 .artifacts/mysql-export/gen-dict.sh。v2 运行库接入后按规则-03 复跑并在此登记最近执行结果。')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 字典版本记录')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('| 日期 | 版本 | 变更 | 批准来源 |')
 [void]$out.AppendLine('|---|---|---|---|')
 [void]$out.AppendLine('| 2026-11-21 | dict-v1.0.0-20261121 | v1 导出迁移登记（ADV-13）；补弱引用清单、数据分级标记与版本记录（PROP-20261121-DICT-GOV-01） | Bean 批准，docs/agents/approvals/ADV-12-approved.json |')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 列定义')
 foreach ($g in ($rows | Group-Object table | Sort-Object Name)) {
   [void]$out.AppendLine('')
   [void]$out.AppendLine('### ' + $g.Name + ' — ' + $desc[$g.Name])
   [void]$out.AppendLine('')
   [void]$out.AppendLine('| 列 | 类型 | 可空 | 键 | 默认 | 说明 |')
   [void]$out.AppendLine('|---|---|---|---|---|')
   foreach ($c in $g.Group) {
     $key = switch ($c.key) { 'PRI' {'PK'} 'UNI' {'UQ'} 'MUL' {'IDX'} default {''} }
     $nullable = if ($c.nullable -eq 'YES') { '是' } else { '否' }
     $dflt = if ($c.'default' -eq '') { '—' } else { $c.'default' }
     $extra = if ($c.extra -match 'auto_increment') { '自增' } elseif ($c.extra -match 'on update') { '自动更新' } else { '' }
     $note = $c.comment
     if ($extra) { if ($note) { $note = $note + '；' + $extra } else { $note = $extra } }
     [void]$out.AppendLine('| ' + $c.col + ' | ' + $c.type + ' | ' + $nullable + ' | ' + $key + ' | ' + $dflt + ' | ' + $note + ' |')
   }
 }
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 数据质量审计（导出时点）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('> 注：本脚本产出仅覆盖 admin 段；DICTIONARY.md 尾部「数据仓与 BI 域字典」为静态维护段（dw/bi 表来自 V1 DDL 迁移基线，非在线导出），由 data_engineer 手工维护，重生成不触及。')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('v1 库历史数据瑕疵（已从种子剔除，.artifacts/mysql-export/ 全量归档保留原貌）：')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('1. sys_user_role 2 行 user_id=373351612644589600：JS 数字精度损坏（真实用户 test 为 …589568），剔除。')
 [void]$out.AppendLine('2. sys_role_menu 17 行 menu_id 指向已删除菜单（122/851/958-971/982-984），剔除。')
 [void]$out.AppendLine('3. sys_permission 1 行 id=376574000000000019 menu_id=962 指向已删菜单：种子中置 NULL（列可空，权限仍生效）。')
 [void]$out.AppendLine('4. sys_user_password_history 12 行 user_id 指向已删用户：运行数据，不入种子。')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('种子行数（与源库精确对账）：dept 26 / role 11 / menu 56 / permission 226 / role_menu 195 / role_permission 1028 / user 21 / user_role 17 / config 4 / role_group 1 / role_group_role 2 / job_slot 2。')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 初始化包用法（ops/mysql/init/）')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('```bash')
 [void]$out.AppendLine('# 空库初始化（顺序执行；01/02 不含 CREATE DATABASE，先建库并连接到目标库）')
 [void]$out.AppendLine('mysql -u<user> -p <db> < ops/mysql/init/01-schema.sql      # 平台库 17 张表（无 bak 遗留表）')
 [void]$out.AppendLine('mysql -u<user> -p <db> < ops/mysql/init/02-seed-core.sql   # 核心种子（用户/角色/菜单/权限/授权/配置）')
 [void]$out.AppendLine('mysql -u<user> -p <logdb> < ops/mysql/init/03-log-schema.sql  # 日志库 sys_user_log（6 张表，仅结构）')
 [void]$out.AppendLine('```')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('## 附：dict-rows.txt 重新导出')
 [void]$out.AppendLine('')
 [void]$out.AppendLine('```bash')
 [void]$out.AppendLine('# 用 information_schema 导出列元数据（TSV：表|列|类型|可空|键|默认|注释|extra）')
 [void]$out.AppendLine('# 中文注释需 --default-character-set=utf8mb4；分隔符用 CONCAT + 0x7C(=|)，注释内的 | 替换为 /(0x2F)')
 [void]$out.AppendLine('# SQL 主体见 .artifacts/mysql-export/gen-dict.sh（ADV-13 会话已验证），导出后 docker cp 到本地')
 [void]$out.AppendLine('docker cp ai-mysql:/tmp/dict-rows.txt .artifacts/mysql-export/dict-rows.txt')
 [void]$out.AppendLine('```')
 $target = Join-Path $root 'docs/architecture/data/DICTIONARY.md'
 New-Item -ItemType Directory -Force -Path (Split-Path -Parent $target) | Out-Null
# 静态维护段保留：DICTIONARY.md 尾部「数据仓与 BI 域字典」（STATIC-SECTION-START 标记起）为手工维护段，
# 重生成时原样提取回填，脚本只再生 admin 段，不触及 dw/bi 内容。
$dictPath = $target
$staticTail = ''
if (Test-Path $dictPath) {
  $existing = Get-Content -Raw $dictPath
  $marker = '<!-- STATIC-SECTION-START: dw-bi -->'
  $idx = $existing.IndexOf($marker)
  if ($idx -ge 0) { $staticTail = $existing.Substring($idx) }
}
if ($staticTail) {
  [void]$out.AppendLine('')
  [void]$out.Append($staticTail)
}
 [System.IO.File]::WriteAllText($target, $out.ToString(), [System.Text.UTF8Encoding]::new($false))
 Write-Output ('written: ' + $target + ' ' + (Get-Item $target).Length + ' bytes')
