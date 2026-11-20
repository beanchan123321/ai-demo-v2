//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6213：受限标识符 record 改名（语义不变）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 死信防丢失/防重三整改：①新增 recordOrThrow 供 DLQ 消费者使用（落库失败抛出触发 RECONSUME_LATER，原 best-effort 吞掉=审计静默丢失）；②record 支持 messageId 去重键（B1 审计链失败批次按 messageId SETNX 防重）；③无 messageId 时按 topic+group+body 摘要生成确定性 key 去重（表无业务唯一列，Redis SETNX 兜底）
package com.aidemo.api.log.service;

import com.aidemo.api.log.vo.DeadLetterReplayRequest;
import com.aidemo.api.log.vo.DeadLetterReplayResult;

/**
 * 日志死信 Service
 * 死信与 poison message 落库，供人工排查与重放
 */
public interface DeadLetterLogService {

    /**
     * 记录一条死信（best-effort：落库失败仅记录 error 日志，不抛异常，
     * 避免死信消费者自身陷入无限重试）。
     * 适用 poison message 等确定性失败路径——重试无意义，丢失可容忍。
     * 去重键由 messageBody 摘要派生（见 {@link #recordDeadLetter(String, String, String, String, String)}）。
     *
     * @param topic         死信主题或原业务主题
     * @param consumerGroup 消费者组
     * @param messageBody   原始消息体
     * @param failReason    失败原因
     */
    void recordDeadLetter(String topic, String consumerGroup, String messageBody, String failReason);

    /**
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB 记录一条死信，落库失败抛出（DLQ 消费者专用）。
     * 与 best-effort 的 {@link #recordDeadLetter} 相反：DLQ 消息代表"重试耗尽仍失败"的最后落库机会，
     * 落库失败必须让异常穿透回 RocketMQ 触发 RECONSUME_LATER（重试上限由监听器
     * maxReconsumeTimes 控制），而不是吞掉后 ACK 造成审计静默丢失；
     * 重复投递由 Redis 去重键保证幂等（已落库过的再次调用按成功返回）。
     *
     * @param topic         死信主题或原业务主题
     * @param consumerGroup 消费者组
     * @param messageBody   原始消息体
     * @param failReason    失败原因
     * @param messageId     业务消息 ID（可空；空则按消息体摘要生成确定性去重键）
     * @throws com.aidemo.common.exception.BusinessException 落库失败时抛出（触发 MQ 重试）
     */
    void recordOrThrow(String topic, String consumerGroup, String messageBody, String failReason, String messageId);

    /**
     * 记录一条死信并显式指定去重键（best-effort 语义同 {@link #recordDeadLetter(String, String, String, String)}）。
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB：审计链写入失败批次按原消息 messageId 去重，
     * 同一条消息反复失败只落一条死信（重放后消费端幂等，无需重复留痕）。
     *
     * @param messageId 业务消息 ID（可空；空则按消息体摘要生成确定性去重键）
     */
    void recordDeadLetter(String topic, String consumerGroup, String messageBody, String failReason, String messageId);

    /**
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 重放待重放死信：按消费组白名单映射回原主题逐条重投
     * 重投成功即标记 replay_time；消费端按 messageId 唯一键幂等，已入库的旧消息重投不会重复落库
     */
    DeadLetterReplayResult replayPending(DeadLetterReplayRequest request);
}
