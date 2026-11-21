 # 【已迁移】数据字典生成器现维护于 scripts/gen-dict-md.ps1（输出 docs/architecture/data/DICTIONARY.md）；本文件保留仅为历史引用兼容，禁止继续使用。
 # 用法：powershell -File docs/data/gen-dict-md.ps1   （需先从 mysql 容器导出 dict-rows.txt，见 DATA-DICTIONARY.md 头注）
 $ErrorActionPreference = 'Stop'
 $root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
 # 源文件按 table_name, ordinal_position 排序；保持原序（Group-Object 按首次出现顺序分组）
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
 [void]$out.AppendLine('> 来源：v1 生产库 sys_user / sys_user_log（MySQL 8.4.8，2026-11-21 导出，ADV-13）。')
 [void]$out.AppendLine('> v1 全库无 FOREIGN KEY 约束，以下「引用关系」为经全量数据孤儿校验的逻辑外键；v2 初始化包见 ops/mysql/init/。')
 [void]$out.AppendLine('> 重新生成：先导出 dict-rows.txt（见文件尾注），再运行本脚本。')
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
 [void]$out.AppendLine('## 列定义')
 foreach ($g in ($rows | Group-Object table | Sort-Object Name)) {
   [void]$out.AppendLine('')
   [void]$out.AppendLine('### ' + $g.Name + ' — ' + $desc[$g.Name])
   [void]$out.AppendLine('')
   [void]$out.AppendLine('| 列 | 类型 | 可空 | 键 | 默认 | 说明 |')
   [void]$out.AppendLine('|---|---|---|---|---|---|')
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
 [System.IO.File]::WriteAllText((Join-Path $root 'docs/data/DATA-DICTIONARY.md'), $out.ToString(), [System.Text.UTF8Encoding]::new($false))
 Write-Output ('written: ' + (Get-Item (Join-Path $root 'docs/data/DATA-DICTIONARY.md')).Length + ' bytes')
