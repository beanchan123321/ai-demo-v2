//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2696：实例 setter 不再直接写静态字段，统一经静态 configure 装配（跨模块测试的 new IdUtil().setIdGenerator(...) 调用形态保持不变）
package com.aidemo.common.util;

import com.aidemo.common.id.SnowflakeIdGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * ID生成工具类
 */
@Component
public class IdUtil {

    private static SnowflakeIdGenerator idGenerator;

    @Autowired
    public void setIdGenerator(SnowflakeIdGenerator idGenerator) {
        configure(idGenerator);
    }

    /** 静态装配入口：实例方法不直接写静态字段（S2696），Spring 注入与单测装配共用 */
    private static void configure(SnowflakeIdGenerator generator) {
        IdUtil.idGenerator = generator;
    }

    /**
     * 生成雪花ID
     *
     * @return 雪花ID
     */
    public static long nextId() {
        return idGenerator.nextId();
    }

    /**
     * 生成字符串格式的雪花ID
     *
     * @return 雪花ID字符串
     */
    public static String nextIdStr() {
        return String.valueOf(idGenerator.nextId());
    }

    /**
     * 解析雪花ID信息
     *
     * @param id 雪花ID
     * @return ID信息
     */
    public static SnowflakeIdGenerator.IdInfo parseId(long id) {
        return SnowflakeIdGenerator.parseId(id);
    }
}
