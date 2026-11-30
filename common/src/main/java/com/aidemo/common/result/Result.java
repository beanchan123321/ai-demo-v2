package com.aidemo.common.result;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应结果类
 * @param <T> 数据类型
 */
// S9438 局部抑制：统一响应体需 Jackson 反序列化/测试构造后 setter 赋值，字段加 final 会破坏该契约；
// Sonar 未识别 Lombok 生成的 setter。
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;
    /** 业务成功状态码 */
    public static final Integer CODE_SUCCESS = 200;
    /** 业务失败（系统异常）状态码 */
    public static final Integer CODE_ERROR = 500;

    /**
     * 状态码
     */
    private Integer code;

    /**
     * 消息
     */
    private String message;

    /**
     * 数据。transient 仅针对 JDK 序列化（泛型 T 无法保证可序列化）；
     * JSON 链路走 getter，序列化结果不变，全仓亦无 JDK 序列化使用方
     */
    private transient T data;

    /**
     * 链路追踪 ID（SEC-039）：
     * 优先取 MDC "traceId"（micrometer-tracing/Brave 自动注入），
     * 回退请求头 X-Request-Id（网关透传）；由 GlobalExceptionHandler 在异常响应中填充，
     * 前端可据此反馈问题定位。成功响应可由业务自行填充，缺省为 null。
     */
    private String traceId;

    public Result(Integer code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public Result(Integer code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }

    /**
     * 成功响应
     */
    public static <T> Result<T> success() {
        return new Result<>(CODE_SUCCESS, "操作成功", null);
    }

    /**
     * 成功响应（带数据）
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(CODE_SUCCESS, "操作成功", data);
    }

    /**
     * 成功响应（自定义消息）
     */
    public static <T> Result<T> success(String message, T data) {
        return new Result<>(CODE_SUCCESS, message, data);
    }

    /**
     * 失败响应
     */
    public static <T> Result<T> error() {
        return new Result<>(CODE_ERROR, "操作失败", null);
    }

    /**
     * 失败响应（自定义消息）
     */
    public static <T> Result<T> error(String message) {
        return new Result<>(CODE_ERROR, message, null);
    }

    /**
     * 失败响应（自定义状态码和消息）
     */
    public static <T> Result<T> error(Integer code, String message) {
        return new Result<>(code, message, null);
    }

    /**
     * 链式附加 traceId（SEC-039）：不影响既有静态工厂调用形态
     */
    public Result<T> withTraceId(String traceId) {
        this.traceId = traceId;
        return this;
    }

    /**
     * 判断是否成功
     */
    public boolean isSuccess() {
        return CODE_SUCCESS.equals(this.code);
    }
}
