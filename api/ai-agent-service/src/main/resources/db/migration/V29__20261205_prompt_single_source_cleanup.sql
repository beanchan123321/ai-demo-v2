-- =====================================================================
-- V29__20261205_prompt_single_source_cleanup.sql
-- B7-1（ADV-233）：提示词单一事实源清理。
--
-- 背景：V22/V25/V27 都用 CONCAT 往提示词尾部追加同一条「本体类发现」规则，导致
--   1) 同一条规则在 4 个 Agent 的提示词里各存一份，改一处不会同步；
--   2) 追加时写死序号，与各 Agent 自身结构冲突：dw 出现两个 12.，admin 从 4 直接跳到 6；
--   3) 提示词里写死了示例用户名，换一个人就变成误导。
--
-- 收敛方式：规则正文改为 ai-agent.prompt-fragments.ontology-discovery（配置一份），
-- 由运行时按「Agent 实际绑定的工具」追加（AgentPromptComposer），库里不再各存一份。
-- 本迁移只做数据清理，不含新增业务规则：
--   1) 删除 Agent / Skill 提示词尾部的重复「本体类发现」段（REPLACE 幂等，不存在即空操作）；
--   2) 兼容空库重放：V27 种子提示词里的同名条目一并删除并把后续条目重新编号；
--   3) 修正 dw 专家的重复序号与内部交叉引用；
--   4) 去掉写死的示例用户名与占位符省略号。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1) Agent：删除 V25 追加的尾段（序号 6. 版本）
-- ---------------------------------------------------------------------
UPDATE `ai_agent`
SET `system_prompt` = REPLACE(
        `system_prompt`,
        CONCAT(
            CHAR(10), CHAR(10),
            '6. **本体类发现**：不确定 `classCode` 时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，',
            '再用返回的 `classCode` 调用 `ontology_resolve_context` / `ontology_preview_objects`；',
            '严禁臆造本体类编码，也不要把动作清单里的数字 `classId` 当作 `classCode`。'),
        '')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%ontology_list_classes%';

-- ---------------------------------------------------------------------
-- 2) Agent：删除 V27 种子里的同名条目（序号 5. 版本，仅空库重放时存在），
--    并把原本的 6. 展示红线 收回为 5.，避免断号。
-- ---------------------------------------------------------------------
UPDATE `ai_agent`
SET `system_prompt` = REPLACE(
        `system_prompt`,
        CONCAT(
            '5. **本体类发现**：不确定 `classCode` 时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，',
            '再用返回的 `classCode` 调用 `ontology_resolve_context` / `ontology_preview_objects`；',
            '严禁臆造本体类编码，也不要把动作清单里的数字 `classId` 当作 `classCode`。',
            CHAR(10)),
        '')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%5. **本体类发现**%';

UPDATE `ai_agent`
SET `system_prompt` = REPLACE(`system_prompt`, '6. **展示红线**', '5. **展示红线**')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%6. **展示红线**%';

-- ---------------------------------------------------------------------
-- 3) 去掉写死的示例用户名与省略号占位符（示例应是通用占位符，不是某个真实账号）
-- ---------------------------------------------------------------------
UPDATE `ai_agent`
SET `system_prompt` = REPLACE(`system_prompt`, '"username":"bean2"', '"username":"<username>"')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%"username":"bean2"%';

UPDATE `ai_agent`
SET `system_prompt` = REPLACE(`system_prompt`, '（如 bean2）', '')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%（如 bean2）%';

UPDATE `ai_agent`
SET `system_prompt` = REPLACE(`system_prompt`, 'keyword="..."', 'keyword="<关键词>"')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `system_prompt` LIKE '%keyword="..."%';

-- ---------------------------------------------------------------------
-- 4) dw 专家：V24 追加时写死了 12.，与既有第 12 条重号。
--    从后往前重排（21→22 … 12→13），并同步第 15 条里的「按第 12 条」交叉引用。
--    每条都以「序号 + 该条独有开头」为键，重复执行时后续步骤匹配不到即为空操作。
-- ---------------------------------------------------------------------
UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '21. 收到 `[工具上限]`', '22. 收到 `[工具上限]`')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%21. 收到 `[工具上限]`%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '20. 收到 `[校验未通过] MISSING_AGGREGATE_RESULT`', '21. 收到 `[校验未通过] MISSING_AGGREGATE_RESULT`')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%20. 收到 `[校验未通过] MISSING_AGGREGATE_RESULT`%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '19. 收到 `[校验未通过] UNFILLED_PLACEHOLDER`', '20. 收到 `[校验未通过] UNFILLED_PLACEHOLDER`')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%19. 收到 `[校验未通过] UNFILLED_PLACEHOLDER`%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '18. 回答中禁止出现方括号占位符', '19. 回答中禁止出现方括号占位符')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%18. 回答中禁止出现方括号占位符%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '17. 有多个数据集都匹配业务描述时', '18. 有多个数据集都匹配业务描述时')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%17. 有多个数据集都匹配业务描述时%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '16. 用户只问', '17. 用户只问')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%16. 用户只问%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '15. 委派请求里给出的「当前日期', '16. 委派请求里给出的「当前日期')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%15. 委派请求里给出的「当前日期%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '14. `[系统事实]` 中没有所需数据集或字段时，按第 12 条',
        '15. `[系统事实]` 中没有所需数据集或字段时，按第 13 条')
WHERE `tenant_id` = 1 AND `deleted` = 0
  AND `system_prompt` LIKE '%14. `[系统事实]` 中没有所需数据集或字段时，按第 12 条%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '13. 委派请求中出现 `[系统事实]` 段落时', '14. 委派请求中出现 `[系统事实]` 段落时')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%13. 委派请求中出现 `[系统事实]` 段落时%';

UPDATE `ai_agent` SET `system_prompt` = REPLACE(`system_prompt`,
        '12. 若用户给出的过滤条件', '13. 若用户给出的过滤条件')
WHERE `tenant_id` = 1 AND `deleted` = 0 AND `system_prompt` LIKE '%12. 若用户给出的过滤条件%';

-- ---------------------------------------------------------------------
-- 5) Skill：删除尾部重复的本体类发现脚注。
--    Skill 指令只描述本 Skill 的 SOP；通用规则由 Agent 系统提示统一承载。
-- ---------------------------------------------------------------------
UPDATE `ai_skill`
SET `instructions_md` = REPLACE(
        `instructions_md`,
        CONCAT(
            CHAR(10), CHAR(10),
            '> 本体类编码不确定时，先调用 `ontology_list_classes` 获取当前租户可见的本体类目录，',
            '再使用返回的 `classCode`。'),
        '')
WHERE `tenant_id` = 1
  AND `deleted` = 0
  AND `instructions_md` LIKE '%ontology_list_classes%';
