//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB - 架构债 A7 回归单测：手工 JSON 基线（JavaTime ISO 输出/数值不转字符串/忽略未知字段/展示层 Long→String）
package com.aidemo.common.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class JsonMapperFactoryTest {

    @Test
    @DisplayName("LocalDateTime 输出 ISO-8601 字符串，而不是时间戳数组")
    void serializesJavaTimeAsIsoString() throws Exception {
        ObjectMapper mapper = JsonMapperFactory.create();
        String json = mapper.writeValueAsString(Map.of("time", LocalDateTime.of(2026, 11, 13, 18, 49, 29)));
        assertEquals("{\"time\":\"2026-11-13T18:49:29\"}", json);
    }

    @Test
    @DisplayName("内部 JSON 保留数值类型，不做 Long→String")
    void keepsNumberTypes() throws Exception {
        ObjectMapper mapper = JsonMapperFactory.create();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 9007199254740993L);

        assertEquals("{\"id\":9007199254740993}", mapper.writeValueAsString(row));
        Object readBack = mapper.readValue("{\"id\":9007199254740993}", Map.class).get("id");
        assertInstanceOf(Number.class, readBack);
    }

    @Test
    @DisplayName("展示层 mapper 将 Long 写成字符串，保住雪花 ID 前端精度")
    void writesLongAsStringForPresentation() throws Exception {
        ObjectMapper mapper = JsonMapperFactory.createWithLongToString();
        assertEquals("\"9007199254740993\"", mapper.writeValueAsString(9007199254740993L));
    }

    @Test
    @DisplayName("忽略未知字段，容忍上下游结构演进")
    void ignoresUnknownProperties() throws Exception {
        ObjectMapper mapper = JsonMapperFactory.create();
        Sample sample = mapper.readValue("{\"name\":\"ai-demo\",\"extra\":1}", Sample.class);
        assertEquals("ai-demo", sample.getName());
    }

    static class Sample {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}