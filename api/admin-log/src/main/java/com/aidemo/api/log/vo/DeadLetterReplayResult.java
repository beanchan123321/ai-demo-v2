//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB（死信重放结果 VO：成功/跳过/失败计数 + 首条失败原因）
package com.aidemo.api.log.vo;

import lombok.Data;

/**
 * 死信重放结果
 */
@Data
public class DeadLetterReplayResult {

    /** 成功重投到原主题的条数 */
    private int replayed;

    /** 跳过条数（无白名单映射等） */
    private int skipped;

    /** 发送失败条数（未标记 replay_time，可再次重放） */
    private int failed;

    /** 首条失败原因（便于排查，避免逐条罗列） */
    private String firstFailReason;
}
