//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P0修安全：op 增加 Bean Validation 白名单约束 + SUPPORTED_OPS 常量，COD-GEN-02/COD-SQL-01）
package com.aidemo.api.warehouse.vo;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.Set;

/** 过滤条件 (WHERE) */
@Data
public class FilterSpec {
    /** op 白名单——与 AiDataQueryServiceImpl.buildFilterCondition 的 switch 分支保持一致（单一语义源） */
    public static final Set<String> SUPPORTED_OPS =
            Set.of("=", "!=", "<>", ">", "<", ">=", "<=", "like", "in", "between", "is null", "is not null");

    private String field;
    /** =, !=, >, <, >=, <=, like, in, between, is null, is not null */
    @Pattern(regexp = "(?i)^(=|!=|<>|>|<|>=|<=|like|in|between|is null|is not null)$",
            message = "过滤操作符非法，仅支持: = != <> > < >= <= like in between is null is not null")
    private String op;
    private Object value;
    /** between 的第二值 */
    private Object value2;
}
