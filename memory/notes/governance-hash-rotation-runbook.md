# governance-hash-rotation-runbook

## 主题
规范文件变更后的治理哈希轮换 runbook（verify_agents.py 全绿路径），2026-11-22

## 现状
DW/BI 迁移批改了三个已登记资产（DICTIONARY.md / data-warehouse.md / gen-dict-md.ps1）但没同步哈希，verify_agents.py 报 5 项失败：3 个 approved content + 1 个 metadata + 1 个 approval digest。

## 根因
verify_agents.py 的 approved content 检查 = 规范文件 SHA256（UTF-8、CRLF 归一 LF）== 批准记录 assets[].sha256；metadata/digest 检查 = 规范正文 frontmatter 与 catalog.json 条目一致、且 catalog 条目 approval.sha256 == 规范文件哈希。文件一改，两处登记都要轮换，漏任何一处校验必红。

## 结论（轮换步骤，顺序固定）
1. 只读核实：列出被改文件 + 找到批准记录里对应 assets[].sha256 旧值（rg 确认出现次数为 1）。
2. 算新哈希：sha256(canonical UTF-8/LF)（用 py 一行脚本，别手算）。
3. 改批准记录：assets[].sha256 换新值，旧值进 previous_sha256（只保留上一级，多级历史不堆叠）；scope 追加一行变更说明；updated_at 刷新。
4. 改 catalog.json：对应 specification 的 version 升版、approval.sha256 换规范文件新哈希、approval.scope 追加说明。注意 catalog 的 approval 块语义是「规范文件自身的哈希+批准来源」，不是批准记录文件的哈希。
5. 若批准记录自身（或 catalog.json）也是 assets 登记资产，最后再算它们的 canonical 哈希并轮换自身条目（本轮 catalog.json 即如此）。
6. py -3 .agents/tools/verify_agents.py 必须全绿再提交。

## 易错点
- TOML 的 developer_instructions 必须包含 registry role['plan'] 与 role['manual'] 的字面路径（verify 的 executable contract references 硬检查）；把 plans 引用改写为「历史归档」文案时要保留精确文件名（如 docs/agents/plans/05-backend.md），只删掉「18项详细工作规划见」这类旧措辞，否则 13 个角色全部报 FAIL。改完 TOML 记得重跑 sync_antigravity_agents.py。
- catalog 工作副本可能是 CRLF 行尾：脚本锚点里的换行要先探测实际 EOL，写 \n 匹配不上 CRLF 文件。
- 中文句号+逗号+引号（。",）这类行尾锚点在 apply_patch 匹配不稳，用「句中唯一短语」定位或走临时脚本。
- 哈希替换前必须 rg -c 确认旧值在目标文件只出现一次；不同规范块可能共用相似 scope 措辞，锚点要含规范专名。
- 规范批量批改禁用「归一化模糊定位」（norm.find(anchor) + 相似度比例）：锚点尾部撞上后续内容会把段落边界算错，2026-11-28 首轮曾吞掉 20 个文件的第 9 节。安全做法是行级精确匹配 + 次数断言（count==1 才替换），改完先跑「9 节结构守卫」再动哈希。
- 批改脚本要在写日志前完成全部产物落盘并让日志序列化可失败兜底；版本 bump 必须幂等（当前 frontmatter != catalog 才写），重跑不二次升版。
- catalog 条目 version bump 后同步改规范 frontmatter version 与 agents/tasks/*-DESIGN.json 的 standards 版本记录，否则 verify 的 metadata/stale standard 检查必红。
- 批准记录/规则文件不在 assets 时无需哈希轮换（.agent/rules 未登记）；AGENTS.md 等根级文档修改后才需要轮换对应条目。

## 复用条件
任何改到 docs/standards/**、docs/architecture/data/** 等已批准资产的批次，收尾前按本 runbook 轮换，验证以 verify_agents.py 1741 项全过为准。
