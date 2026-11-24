package com.aidemo.api.monitor.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 通知渠道配置实体类
 * <p>支持多种通知渠道：邮箱、短信、钉钉企业机器人、企业微信机器人</p>
 */
@Data
public class NotificationChannel {
    
    /** 主键 ID */
    private Long id;
    
    /** 渠道名称 */
    private String name;
    
    /** 渠道类型：EMAIL、SMS、DINGTALK、WECHAT */
    private String type;
    
    /** 
     * 配置参数 JSON
     * EMAIL: {"host":"smtp.aliyun.com","port":465,"username":"xxx@aliyun.com","password":"xxx"}
     * SMS: {"accessToken":"xxx","signName":"ai-demo","templateCode":"SMS_XXX"}
     * DINGTALK: {"webhookUrl":"https://oapi.dingtalk.com/robot/send?access_token=xxx","secretAuth":true,"secret":"xxx"}
     * WECHAT: {"webhookUrl":"https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=xxx"}
     */
    private String config;
    
    /** 测试状态：success/fail/error */
    private String testStatus;
    
    /** 测试错误信息 */
    private String testErrorMessage;
    
    /** 最后测试时间 */
    private LocalDateTime lastTestTime;
    
    /** 是否启用：0=禁用，1=启用 */
    private Integer enabled;
    
    /** 优先级（数字越小优先级越高） */
    private Integer priority;
    
    /** 创建人 */
    private String createBy;
    
    /** 更新人 */
    private String updateBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
