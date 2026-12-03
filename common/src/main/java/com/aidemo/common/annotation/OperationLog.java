package com.aidemo.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.TYPE}) // 审计全覆盖：允许类级标注
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {
    String module();
    String operation();
    String description() default "";

    /** 是否属于等保安全审计事件（登录/权限/角色/配置/密码/导入导出/删除等切面也会自动兜底标为 true） */
    boolean isAudit() default false;

    /** 风险等级：LOW / MEDIUM / HIGH */
    String riskLevel() default "LOW";

    /** 操作对象类型（如 SYS_USER / SYS_ROLE / SYS_CONFIG） */
    String resourceType() default "";
}
