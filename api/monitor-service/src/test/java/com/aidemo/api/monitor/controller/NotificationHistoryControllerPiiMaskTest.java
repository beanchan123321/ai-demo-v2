//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 通知历史 page/detail 出参 PII 掩码响应断言（PRJ-PII-04）：
//  两处口径一致——手机号/邮箱形态 token 掩码、中文姓名不动；mock Service 与 ButtonPermissionChecker
//  （权限放行路径，按钮校验自身逻辑见 ButtonPermissionCheckerTest）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：page/detail 入参随 Controller 翻转改 body 对象（NotificationHistoryPageQuery/IdRequest）
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.dto.NotificationHistoryPageQuery;
import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.service.NotificationHistoryService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * NotificationHistoryController 展示层脱敏单元测试（mock 依赖，不依赖外部环境）
 */
@DisplayName("通知历史 page/detail recipient 掩码测试")
class NotificationHistoryControllerPiiMaskTest {

    private NotificationHistoryService notificationHistoryService;
    private NotificationHistoryController controller;

    @BeforeEach
    void setUp() {
        notificationHistoryService = mock(NotificationHistoryService.class);
        ButtonPermissionChecker checker = mock(ButtonPermissionChecker.class);
        controller = new NotificationHistoryController(notificationHistoryService, checker);
    }

    private static MonitorNotificationHistory history(Long id, String recipient) {
        MonitorNotificationHistory entity = new MonitorNotificationHistory();
        entity.setId(id);
        entity.setRecipient(recipient);
        return entity;
    }

    @Test
    @DisplayName("page：分页出参 recipient 统一掩码（手机号/邮箱掩码，姓名不动）")
    void pageMasksRecipients() {
        when(notificationHistoryService.page(null, null, null, null, 1, 20))
                .thenReturn(PageResult.of(List.of(
                        history(1L, "13800001234"),
                        history(2L, "zhangsan@example.com"),
                        history(3L, "张三"),
                        history(4L, "13800001234,zhangsan@example.com,李四")), 4L, 1, 20));

        NotificationHistoryPageQuery query = new NotificationHistoryPageQuery();
        query.setPageNum(1);
        query.setPageSize(20);
        Result<PageResult<MonitorNotificationHistory>> response = controller.page("1", query);
        List<MonitorNotificationHistory> records = response.getData().getRecords();
        assertEquals("138****1234", records.get(0).getRecipient());
        assertEquals("z***@example.com", records.get(1).getRecipient());
        assertEquals("张三", records.get(2).getRecipient());
        assertEquals("138****1234,z***@example.com,李四", records.get(3).getRecipient());
    }

    @Test
    @DisplayName("detail：详情出参 recipient 掩码，与 page 口径一致")
    void detailMasksRecipient() {
        when(notificationHistoryService.getById(9L)).thenReturn(history(9L, "+8613800001234"));
        when(notificationHistoryService.getById(10L)).thenReturn(history(10L, "a@x.com"));

        assertEquals("+86138****1234", controller.getById("10001", idSo(9L)).getData().getRecipient());
        assertEquals("a***@x.com", controller.getById("10001", idSo(10L)).getData().getRecipient());
    }

    @Test
    @DisplayName("detail：recipient 为中文姓名/用户 ID 原样返回；null 不抛错")
    void detailNonPiiAndNullRecipient() {
        when(notificationHistoryService.getById(11L)).thenReturn(history(11L, "张三"));
        when(notificationHistoryService.getById(12L)).thenReturn(history(12L, null));

        assertEquals("张三", controller.getById("10001", idSo(11L)).getData().getRecipient());
        assertEquals(null, controller.getById("10001", idSo(12L)).getData().getRecipient());
    }

    /** URL去ID 后 detail 入参为 body IdRequest */
    private static IdRequest idSo(Long id) {
        IdRequest request = new IdRequest();
        request.setId(id);
        return request;
    }
}
