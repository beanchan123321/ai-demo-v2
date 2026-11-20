//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - D4 回归：selectPending 的 fail_reason 三值逻辑漏行修复（COALESCE）真库行为验证
package com.aidemo.api.log.integration;

import com.aidemo.api.log.consumer.UserOperationLogConsumer;
import com.aidemo.api.log.entity.LogDeadLetter;
import com.aidemo.api.log.entity.OperationLogMessage;
import com.aidemo.api.log.mapper.LogDeadLetterMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;
import com.aidemo.common.util.TimeZones;

/**
 * 操作日志全链路集成测试
 * 使用 MySQL Testcontainer 测试 RocketMQ消息 → Consumer解析 → Service持久化 → MySQL查询
 * 消费者为批量模式（RocketMQListener<List<String>>），断言均基于计数增量/唯一业务键过滤，
 * 不依赖测试方法执行顺序
 */
// 【等保2.0 B4-3/B4-4】无 Docker 的机器上跳过而不是报错，避免本地/流水线把"环境缺失"当成"代码失败"
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("操作日志全链路集成测试 (Testcontainers + MySQL)")
class OperationLogIntegrationTest {

    @Container
    // mysql:8.4 与生产环境一致且本地已缓存；Docker Hub 拉取受限环境可离线启动容器
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("sys_user_log")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureMySQL(DynamicPropertyRegistry registry) {
        String jdbcUrl = String.format(
                "jdbc:mysql://%s:%d/sys_user_log?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false&tinyInt1isBit=false",
                mysql.getHost(), mysql.getMappedPort(3306)
        );
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", mysql::getUsername);
        registry.add("spring.datasource.password", mysql::getPassword);
    }

    @Autowired
    private UserOperationLogConsumer consumer;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private LogDeadLetterMapper logDeadLetterMapper;

    @Test
    @DisplayName("操作日志消息 → Consumer解析 → MySQL持久化成功")
    void testOperationLogPersistence() throws Exception {
        // 1. Build an OperationLogMessage
        OperationLogMessage msg = new OperationLogMessage();
        msg.setMessageId("it-test-msg-op-001");
        msg.setModule("用户管理");
        msg.setOperation("login");
        msg.setDescription("用户登录");
        msg.setHttpMethod("POST");
        msg.setRequestUri("/api/auth/login");
        msg.setRequestParams("{\"username\":\"admin\"}");
        msg.setExecutionTime(150L);
        msg.setStatus(1);
        msg.setErrorMsg(null);
        msg.setOperatorId(1L);
        msg.setOperatorName("admin");
        msg.setIp("192.168.1.100");

        // 2. Serialize to JSON (simulating what RocketMQ producer does)
        String json = objectMapper.writeValueAsString(msg);

        // 3. Consumer processes the message (batch API)
        consumer.onMessage(json);

        // 4. Verify the log was persisted in MySQL (unique module+operation filter, order-independent)
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_operation_log WHERE module = ? AND operation = ?",
                Integer.class, "用户管理", "login"
        );
        assertNotNull(count);
        assertEquals(1, count, "Exactly one log record should be persisted");

        // 5. Verify the log content
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT * FROM user_operation_log WHERE module = ? AND operation = ?",
                "用户管理", "login"
        );
        assertEquals("it-test-msg-op-001", row.get("message_id"));
        assertEquals("用户登录", row.get("description"));
        assertEquals("POST", row.get("http_method"));
        assertEquals("/api/auth/login", row.get("request_uri"));
        assertEquals(150L, ((Number) row.get("execution_time")).longValue());
        assertEquals(1, ((Number) row.get("status")).intValue());
        assertEquals(1L, ((Number) row.get("operator_id")).longValue());
        assertEquals("admin", row.get("operator_name"));
        assertEquals("192.168.1.100", row.get("ip"));
    }

    @Test
    @DisplayName("messageId 幂等：同一消息重复消费不重复落库")
    void testMessageIdIdempotency() throws Exception {
        OperationLogMessage msg = new OperationLogMessage();
        msg.setMessageId("it-test-msg-idem-001");
        msg.setModule("幂等测试模块");
        msg.setOperation("idem");
        msg.setHttpMethod("GET");
        msg.setStatus(1);
        String json = objectMapper.writeValueAsString(msg);

        // 同一 messageId 的消息消费两次（模拟 RocketMQ 重投）
        consumer.onMessage(json);
        consumer.onMessage(json);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_operation_log WHERE message_id = ?",
                Integer.class, "it-test-msg-idem-001"
        );
        assertNotNull(count);
        assertEquals(1, count, "Duplicate messageId should be deduplicated by unique key");
    }

    @Test
    @DisplayName("多条操作日志消息 → 全部持久化成功")
    void testMultipleOperationLogs() throws Exception {
        for (int i = 1; i <= 5; i++) {
            OperationLogMessage msg = new OperationLogMessage();
            msg.setMessageId("it-test-msg-multi-" + i);
            msg.setModule("测试模块");
            msg.setOperation("test-" + i);
            msg.setDescription("测试操作 #" + i);
            msg.setHttpMethod("GET");
            msg.setRequestUri("/api/test/" + i);
            msg.setExecutionTime((long) (i * 10));
            msg.setStatus(1);
            msg.setOperatorId((long) i);
            msg.setOperatorName("user-" + i);
            msg.setIp("10.0.0." + i);

            String json = objectMapper.writeValueAsString(msg);
            consumer.onMessage(json);
        }

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_operation_log WHERE module = ?",
                Integer.class, "测试模块"
        );
        assertNotNull(count);
        assertEquals(5, count, "All 5 log records should be persisted");
    }

    @Test
    @DisplayName("失败操作日志（status=0） — 包含错误信息持久化")
    void testFailedOperationLog() throws Exception {
        OperationLogMessage msg = new OperationLogMessage();
        msg.setMessageId("it-test-msg-fail-001");
        msg.setModule("角色管理");
        msg.setOperation("delete");
        msg.setDescription("删除角色失败");
        msg.setHttpMethod("DELETE");
        msg.setRequestUri("/api/role/999");
        msg.setRequestParams("{\"id\":999}");
        msg.setExecutionTime(200L);
        msg.setStatus(0);
        msg.setErrorMsg("角色不存在");
        msg.setOperatorId(2L);
        msg.setOperatorName("manager");
        msg.setIp("192.168.1.200");

        String json = objectMapper.writeValueAsString(msg);
        consumer.onMessage(json);

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT * FROM user_operation_log WHERE module = ? AND operation = ?",
                "角色管理", "delete"
        );
        assertEquals(0, ((Number) row.get("status")).intValue(), "Status should be 0 (failed)");
        assertEquals("角色不存在", row.get("error_msg"));
    }

    @Test
    @DisplayName("无效JSON消息 — poison message 跳过并落死信表，不抛异常")
    void testInvalidJsonMessage() {
        String invalidJson = "{invalid json!!!";

        // 先记录基线计数（断言增量，避免依赖测试执行顺序）
        Integer countBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_operation_log", Integer.class);
        Integer deadLetterBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM log_dead_letter", Integer.class);

        // poison message 不再抛异常重试，而是跳过该条并落死信表
        assertDoesNotThrow(() -> consumer.onMessage(invalidJson),
                "Consumer should skip poison message without throwing");

        // 操作日志表无增量
        Integer countAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_operation_log", Integer.class);
        assertNotNull(countBefore);
        assertNotNull(countAfter);
        assertEquals(countBefore, countAfter, "No log should be persisted for invalid JSON");

        // 死信表记录 +1（供人工排查）
        Integer deadLetterAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM log_dead_letter", Integer.class);
        assertNotNull(deadLetterBefore);
        assertNotNull(deadLetterAfter);
        assertEquals(deadLetterBefore + 1, deadLetterAfter,
                "Poison message should be recorded in log_dead_letter");
    }

    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB D4：selectPending 对 fail_reason 为 NULL 的行不可漏（三值逻辑）
    @Test
    @DisplayName("selectPending：fail_reason 为 NULL 的死信（非 poison）进入待重放清单，poison 行被排除")
    void selectPendingIncludesNullFailReasonRows() {
        // 清理本用例自造数据，避免依赖执行顺序
        jdbcTemplate.update("DELETE FROM log_dead_letter WHERE fail_reason IS NULL OR fail_reason LIKE 'D4%'");

        // 1. fail_reason=NULL 的重试耗尽死信（落库时未传原因的历史数据）
        LogDeadLetter nullReason = new LogDeadLetter();
        nullReason.setId(920001L);
        nullReason.setTopic("%DLQ%user-operation-log-group");
        nullReason.setConsumerGroup("user-operation-log-group");
        nullReason.setMessageBody("{\"messageId\":\"d4-null-1\"}");
        nullReason.setFailReason(null);
        nullReason.setCreateTime(java.time.LocalDateTime.now(TimeZones.CN));
        logDeadLetterMapper.insert(nullReason);

        // 2. fail_reason=重试耗尽 的正常待重放行
        LogDeadLetter exhausted = new LogDeadLetter();
        exhausted.setId(920002L);
        exhausted.setTopic("%DLQ%access-audit-log-group");
        exhausted.setConsumerGroup("access-audit-log-group");
        exhausted.setMessageBody("{\"messageId\":\"d4-exhausted-1\"}");
        exhausted.setFailReason("D4重试耗尽(reconsumeTimes=3)进入死信队列");
        exhausted.setCreateTime(java.time.LocalDateTime.now(TimeZones.CN));
        logDeadLetterMapper.insert(exhausted);

        // 3. poison 行（JSON 反序列化失败）必须被排除
        LogDeadLetter poison = new LogDeadLetter();
        poison.setId(920003L);
        poison.setTopic("user-operation-log");
        poison.setConsumerGroup("user-operation-log-group");
        poison.setMessageBody("{invalid}");
        poison.setFailReason("JSON反序列化失败: Unrecognized token");
        poison.setCreateTime(java.time.LocalDateTime.now(TimeZones.CN));
        logDeadLetterMapper.insert(poison);

        java.util.List<LogDeadLetter> pending = logDeadLetterMapper.selectPending(null, null, 1000);
        java.util.Set<Long> pendingIds = new java.util.HashSet<>();
        for (LogDeadLetter d : pending) {
            pendingIds.add(d.getId());
        }

        assertTrue(pendingIds.contains(920001L),
                "fail_reason 为 NULL 的死信必须进入待重放清单（原 NOT LIKE 三值逻辑漏行）");
        assertTrue(pendingIds.contains(920002L), "重试耗尽死信应进入待重放清单");
        assertFalse(pendingIds.contains(920003L), "poison 死信应被排除在重放清单外");
    }
}
