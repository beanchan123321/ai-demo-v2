package com.aidemo.common.annotation;

import java.lang.annotation.*;

@Target({ElementType.METHOD, ElementType.TYPE}) //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 审计全覆盖：允许类级标注
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {
    String module();
    String operation();
    String description() default "";
}
