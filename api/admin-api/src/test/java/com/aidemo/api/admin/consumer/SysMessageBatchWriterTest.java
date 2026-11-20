//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
package com.aidemo.api.admin.consumer;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.api.admin.mapper.SysMessageMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link SysMessageBatchWriter} 微批写入语义单元测试：
 * submit 同步等待本批落库（后台 20ms/64 条微批），失败以非受检异常上抛（消费端转 MQ 重试，重投靠 dedup_key 幂等）。
 */
@ExtendWith(MockitoExtension.class)
class SysMessageBatchWriterTest {

    @Mock
    private SysMessageMapper sysMessageMapper;

    @Mock
    private ObjectProvider<MeterRegistry> meterRegistryProvider;

    private SysMessageBatchWriter writer;

    @BeforeEach
    void setUp() {
        writer = new SysMessageBatchWriter(sysMessageMapper, meterRegistryProvider);
        writer.start();
    }

    @AfterEach
    void tearDown() {
        writer.stop();
    }

    private SysMessage row(long id) {
        SysMessage message = new SysMessage();
        message.setId(id);
        message.setUserId(100L);
        message.setDedupKey("ALARM:" + id);
        return message;
    }

    @Test
    @DisplayName("submit 正常路径：一个刷批间隔（20ms）内落库并同步返回")
    void submitFlushesToMapperWithinInterval() {
        List<SysMessage> rows = List.of(row(1L), row(2L));
        when(sysMessageMapper.insertBatchIgnore(anyList())).thenReturn(2);

        assertDoesNotThrow(() -> writer.submit(rows));

        verify(sysMessageMapper).insertBatchIgnore(rows);
    }

    @Test
    @DisplayName("落库失败：submit 同步上抛非受检异常，交消费端转 MQ 重试")
    void submitPropagatesFlushFailure() {
        when(sysMessageMapper.insertBatchIgnore(anyList()))
                .thenThrow(new RuntimeException("db down"));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> writer.submit(List.of(row(3L))));

        assertTrue(ex.getCause() instanceof RuntimeException);
    }

    @Test
    @DisplayName("空批次：不入队、不触发落库")
    void submitEmptyRowsNoop() {
        assertDoesNotThrow(() -> writer.submit(List.of()));

        verifyNoInteractions(sysMessageMapper);
    }
}
