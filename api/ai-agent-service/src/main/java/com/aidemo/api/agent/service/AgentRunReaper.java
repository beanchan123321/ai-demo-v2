package com.aidemo.api.agent.service;

import com.aidemo.api.agent.mapper.AiAgentRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 僵尸 RUNNING 任务定时巡检清理器（Reaper）：
 * 节点异常重启或长连接失联后，自动将超期未更新的 RUNNING 任务收敛为 ABORTED。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentRunReaper {

    private static final long STALE_THRESHOLD_SECONDS = 240L;

    private final AiAgentRunMapper runMapper;

    @Scheduled(fixedDelay = 60_000L)
    public void reapStaleRuns() {
        try {
            int affected = runMapper.abortStaleRunningRuns(
                    LocalDateTime.now().minusSeconds(STALE_THRESHOLD_SECONDS));
            if (affected > 0) {
                log.warn("僵尸 RUNNING 任务巡检清理完成: abortedCount={}", affected);
            }
        } catch (Exception ex) {
            log.debug("僵尸 RUNNING 任务巡检忽略异常: {}", ex.getMessage());
        }
    }
}
