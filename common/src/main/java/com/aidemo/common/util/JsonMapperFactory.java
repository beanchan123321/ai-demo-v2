//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB - 新增手工 JSON 唯一配置入口，整改架构债 A7（多处 new ObjectMapper 绕过全局配置）
package com.aidemo.common.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * 手工 JSON 序列化的唯一配置入口（Jackson 2）。
 *
 * <p>架构债 A7：服务内曾多处 {@code new ObjectMapper()}，各自为政且未注册 JavaTimeModule，
 * 一旦序列化 LocalDateTime/LocalDate 就会抛 InvalidDefinitionException，或与 HTTP 层
 * （Boot 4 走 Jackson 3）的时间输出形态不一致。凡需要在代码中手工
 * {@code readTree / readValue / writeValueAsString}，一律从本工厂取 mapper，禁止再 new。</p>
 *
 * <p>注意：{@link #create()} <b>不带</b> Long→String。内部 JSON（配置落库、缓存、MQ、
 * 外部引擎报文）往返必须保持数值原类型；面向前端的长整型 ID 由各服务 Jackson3Config
 * 在 HTTP 层统一转字符串。</p>
 */
public final class JsonMapperFactory {

    private JsonMapperFactory() {
    }

    /**
     * 统一内部 JSON 基线：Java 8 时间类型 + 日期不写时间戳 + 忽略未知字段。
     */
    public static ObjectMapper create() {
        return build(false);
    }

    /**
     * 基线 + Long→String：仅用于需要交给前端 JS 解析的 JSON 字符串
     * （64 位雪花 ID 超出 JS 安全整数范围）。仅供 common JacksonConfig 等展示层使用。
     */
    public static ObjectMapper createWithLongToString() {
        return build(true);
    }

    private static ObjectMapper build(boolean longToString) {
        JsonMapper mapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .build();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        if (longToString) {
            SimpleModule longModule = new SimpleModule("LongToStringModule");
            longModule.addSerializer(Long.class, ToStringSerializer.instance);
            longModule.addSerializer(Long.TYPE, ToStringSerializer.instance);
            mapper.registerModule(longModule);
        }
        return mapper;
    }
}