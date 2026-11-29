> 来源：ADV-152 批次3/4 收口（2026-11-30）｜作者：main_orchestrator（单会话执行）｜最后验证：2026-11-30

# ADV-152 Sonar 批次3/4：CRITICAL 148→8 收口经验

## 现状

Sonar 最高化后本地 SonarQube（projectKey `beanchan123321_ai-demo-v2`）存量 CRITICAL 148 条，集中于 kb-service / data-warehouse / common / admin-api，规则分布 S1192×43、S1541×39、S134×16、S1067×16 及杂项。批次3（commit a793a4c，62 文件）+ 批次4（commit 9f73d08，13 文件）+ S1192 补漏（commit 60e1724）后复扫：CRITICAL 8 条（全部安全类 NEEDS-ACCEPT：TotpUtil S4790×1、Sm4Util S5542×4、TlsSupport S5527×1+S4830×2），BLOCKER 0/MAJOR 107/MINOR 136/INFO 6。

## 根因与教训

1. **拆辅助方法丢 return**：批次3 BiSqlValidator 拆方法时只搬代码不搬 return，造成编译损伤——机械拆解必须逐方法核对入口分支的 return/异常路径，编译验证放在分片内而不是攒到最后。
2. **复杂度拆分模式**（批次4 验证有效）：解析器参数表化（SecretReencryptTool VALUE_OPTIONS 用 record 选项表替巨型 if）、事务回调拆分（Neo4j writeNodes/writeEdges 按节点/边两方法，注意 `TransactionContext` 落库与 `Transaction` 提交职责分离）、转换器抽方法（Milvus toWikiHits / ES toVectorCandidates）、控制器数据装配下沉（ChartController fillDataRows）。
3. **S1192 漏网模式**：同文件多分支重复字面量必须全量 `rg` 核对，只修扫描报告点位会漏同文件其他分支（AiGatewayClient X-Internal-Token / EsIndexWriter doc_id / SecretReencryptTool SECRET_KEYS 均为此类）。
4. **Java record 静态常量初始化顺序**：VALUE_OPTIONS 引用 OPTION_* 常量时后置声明会 `illegal forward reference` 编译错——被引用常量必须前置。
5. **旧提交快照行号偏移**：Sonar 复扫报告行号与当前文件可能偏移，核对以当前文件内容为准，不逐行追旧快照。

## 结论

CRITICAL 清零到「仅剩安全类 NEEDS-ACCEPT」是本阶段的正确收口线：S4790/S5542/S5527/S4830 是密钥派生、国密填充、TLS 校验类规则，修复涉及密码学行为变更，须单独评估而非机械修复。GitNexus detect-changes 报 HIGH（13 文件/37 符号/12 执行流），人工复核为语义保持重构无行为回归后放行——HIGH 不静默，但语义保持类重构可以记录结论后提交。

## 复用条件

- 下轮 MAJOR 107（S1176×2180 已在批次2 后自然下降）与覆盖率 90% 路线：优先复用复杂度拆分模式与 S1192 全量 rg 核对法。
- 8 条安全保留项走 NEEDS-ACCEPT 台账，不动代码；如 Bean 决策修复，按密码学行为变更流程单独立项。
- Notion 07 分区批次3/4 结论行因审批策略 never 未写入，文案已备在 docs/notes/notion-sync/sync.md 本批段落，权限恢复后补写。
