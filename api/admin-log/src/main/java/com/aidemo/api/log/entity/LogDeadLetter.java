//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.log.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 日志死信实体
 * 记录消费失败进入死信队列的消息（重试耗尽）以及消费端识别出的 poison message（反序列化失败直接丢弃），
 * 落库供人工排查与后续重放
 */
@Data
public class LogDeadLetter {

    /** 主键ID (雪花ID) */
    private Long id;

    /** 原消息主题（%DLQ% 前缀的死信主题或原始业务主题） */
    private String topic;

    /** 消费者组 */
    private String consumerGroup;

    /** 原始消息体 */
    private String messageBody;

    /** 失败原因 */
    private String failReason;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 重放完成时间（NULL=待重放；重投成功后回填，重复入库由消费端 message_id 唯一键兜底） */
    private LocalDateTime replayTime;

    /** //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 重放结果摘要（含 MQ msgId，便于对账） */
    private String replayResult;
}
