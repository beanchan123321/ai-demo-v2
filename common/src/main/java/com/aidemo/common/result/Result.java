//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1948：泛型 data 字段标 transient（全仓无 JDK 序列化，Redis/HTTP 均走 JSON，getter 序列化不受影响）。S9438 不可加 final：data-bi/terminal-monitoring 等模块经 Jackson 反序列化到 Result.class 依赖 setter
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-039：新增 traceId 字段贯通链路追踪；保留 3 参构造与既有静态工厂完全兼容（前端多余字段不受影响）
package com.aidemo.common.result;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应结果类
 * @param <T> 数据类型
 */
@Data
@NoArgsConstructor
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 状态码
     */
    private Integer code;

    /**
     * 消息
     */
    private String message;

    /**
     * 数据。transient 仅针对 JDK 序列化（S1948：泛型 T 无法保证可序列化）；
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
        return new Result<>(200, "操作成功", null);
    }

    /**
     * 成功响应（带数据）
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(200, "操作成功", data);
    }

    /**
     * 成功响应（自定义消息）
     */
    public static <T> Result<T> success(String message, T data) {
        return new Result<>(200, message, data);
    }

    /**
     * 失败响应
     */
    public static <T> Result<T> error() {
        return new Result<>(500, "操作失败", null);
    }

    /**
     * 失败响应（自定义消息）
     */
    public static <T> Result<T> error(String message) {
        return new Result<>(500, message, null);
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
        return this.code != null && this.code == 200;
    }
}
