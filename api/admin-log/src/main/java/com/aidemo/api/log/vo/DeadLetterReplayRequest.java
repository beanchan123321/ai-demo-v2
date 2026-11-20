//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB（死信重放请求 VO：支持按消费组/起始时间过滤，默认只重放"重试耗尽"类死信）
package com.aidemo.api.log.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 死信重放请求
 * 不传参数 = 重放全部待重放（replay_time IS NULL 且非 poison）死信
 */
@Data
public class DeadLetterReplayRequest {

    /** 可选：只重放该消费组的死信（必须属于已知日志消费组白名单） */
    private String consumerGroup;

    /** 可选：只重放该时间之后落库的死信 */
    private LocalDateTime startTime;

    /** 单次重放上限（默认 500，防一次投递过多压垮消费端） */
    private Integer limit;
}
