package com.aidemo.common.aspect;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OperationLogAspect 单写审计标签与脱敏单元测试")
class OperationLogAspectTest {

    @Mock
    private RocketMQTemplate rocketMQTemplate;

    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        OperationLogContext.clear();
    }

    @Test
    @DisplayName("高危操作仅发送1条操作日志消息，补齐审计标签与脱敏快照")
    void highRiskOperationSingleWriteWithAuditTagsAndMasking() throws Throwable {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/admin/user/reset-password");
        request.addHeader("X-User-Id", "1001");
        request.addHeader("X-Operator-Name", "sec_admin");
        request.addHeader("X-Request-Id", "req-trace-999");
        request.addHeader("X-Trace-Id", "trace-abc-123");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        OperationLogAspect aspect = new OperationLogAspect(objectMapper, rocketMQTemplate);
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        MethodSignature sig = mock(MethodSignature.class);
        Method method = DummyController.class.getMethod("resetPassword", Map.class);
        OperationLog ann = method.getAnnotation(OperationLog.class);

        Map<String, Object> reqPayload = Map.of(
                "userId", 2002L,
                "password", "SuperSecret!123",
                "totpSecret", "JBSWY3DPEHPK3PXP",
                "phone", "13812345678"
        );

        when(pjp.getSignature()).thenReturn(sig);
        when(sig.getMethod()).thenReturn(method);
        when(sig.getParameterNames()).thenReturn(new String[]{"payload"});
        when(pjp.getArgs()).thenReturn(new Object[]{reqPayload});
        when(pjp.proceed()).thenAnswer(inv -> {
            OperationLogContext.setBeforeValue(Map.of("status", 1, "token", "raw-token-xyz"));
            OperationLogContext.setAfterValue(Map.of("status", 0, "password", "NewPass#456"));
            return "ok";
        });

        Object res = aspect.around(pjp, ann);
        assertEquals("ok", res);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Message<String>> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate, times(1))
                .asyncSend(eq("user-operation-log"), msgCaptor.capture(), any(SendCallback.class));

        String json = msgCaptor.getValue().getPayload();
        Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<>() {});

        assertEquals(1, parsed.get("isAudit"));
        assertEquals("HIGH", parsed.get("riskLevel"));
        assertEquals("SYS_USER", parsed.get("resourceType"));
        assertEquals("2002", parsed.get("resourceId"));
        assertEquals("trace-abc-123", parsed.get("traceId"));
        assertEquals(1, parsed.get("status"));

        String requestParams = String.valueOf(parsed.get("requestParams"));
        assertFalse(requestParams.contains("SuperSecret!123"));
        assertFalse(requestParams.contains("JBSWY3DPEHPK3PXP"));
        assertFalse(requestParams.contains("13812345678"));
        assertTrue(requestParams.contains("******"));

        String beforeValue = String.valueOf(parsed.get("beforeValue"));
        String afterValue = String.valueOf(parsed.get("afterValue"));
        assertNotNull(beforeValue);
        assertNotNull(afterValue);
        assertFalse(beforeValue.contains("raw-token-xyz"));
        assertFalse(afterValue.contains("NewPass#456"));
    }

    @Test
    @DisplayName("普通只读查询不标记为等保审计事件")
    void readOnlyQueryIsNotMarkedAsAudit() throws Throwable {
        OperationLogAspect aspect = new OperationLogAspect(objectMapper, rocketMQTemplate);
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        MethodSignature sig = mock(MethodSignature.class);
        Method method = DummyController.class.getMethod("listLogs");
        OperationLog ann = method.getAnnotation(OperationLog.class);

        when(pjp.getSignature()).thenReturn(sig);
        when(sig.getMethod()).thenReturn(method);
        when(sig.getParameterNames()).thenReturn(new String[]{});
        when(pjp.getArgs()).thenReturn(new Object[]{});
        when(pjp.proceed()).thenReturn("ok");

        aspect.around(pjp, ann);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Message<String>> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate, times(1))
                .asyncSend(eq("user-operation-log"), msgCaptor.capture(), any(SendCallback.class));
        Map<String, Object> parsed = objectMapper.readValue(msgCaptor.getValue().getPayload(), new TypeReference<>() {});
        assertEquals(0, parsed.get("isAudit"));
        assertEquals("LOW", parsed.get("riskLevel"));
    }

    static class DummyController {
        @OperationLog(module = "用户管理", operation = "重置密码", description = "重置用户密码",
                isAudit = true, riskLevel = "HIGH", resourceType = "SYS_USER")
        public String resetPassword(Map<String, Object> payload) {
            return "ok";
        }

        @OperationLog(module = "用户管理", operation = "分页查询用户", description = "查询用户列表")
        public String listLogs() {
            return "ok";
        }
    }
}
