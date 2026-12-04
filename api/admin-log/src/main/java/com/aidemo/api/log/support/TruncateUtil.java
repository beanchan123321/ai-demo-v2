// 增加 TEXT 大列写入截断上限（压测根因修复：request_params/error_msg/exception_message/stack_trace 原先无界入库，列表页响应被放大到 10s+）
// SEC-018/N5：REQUEST_ID_MAX 100→64（与三张日志表 request_id varchar(64) 列宽对齐，生产端 OperationLogAspect 同口径截断）
// 截断正确性三修复（COD-FILE-01 外部输入定上限）：①新增 ACCESS_URI_MAX=500（access_uri 列宽 varchar(500)，原误用 URI_MAX=255 截短合法 URI）；②truncate 代理对回退（charAt 边界落在高代理上时少截一位，避免落库孤立代理→乱码）；③新增 truncateUtf8Bytes 按 UTF-8 字节截断（text 列上限是 65535 字节而非字符，原 60000 字符全 CJK 可达 18 万字节直接插入失败）
package com.aidemo.api.log.support;

import java.nio.charset.StandardCharsets;

/**
 * 消费端字段防御性截断工具
 * MQ 消息体由各生产服务组装，字段长度不可控，超出落库列宽会导致整条 insert 失败并触发无意义重试。
 * 消费时统一按数据库 varchar 列宽截断（保留前缀便于排查）。
 * 列宽与 mysql/init/init.sql 中 sys_user_log 库表结构保持一致。
 */
public final class TruncateUtil {

    /** message_id 列宽（UUID 36 字符可完整保留） */
    public static final int MESSAGE_ID_MAX = 40;
    /** module / operation 列宽 */
    public static final int MODULE_MAX = 50;
    /** operation 列宽 */
    public static final int OPERATION_MAX = 50;
    /** description 列宽 */
    public static final int DESCRIPTION_MAX = 255;
    /** http_method 列宽 */
    public static final int HTTP_METHOD_MAX = 10;
    /** request_uri 截断上限（user_operation_log/operation_exception_log.request_uri 列宽 255） */
    public static final int URI_MAX = 255;
    /** // access_audit_log.access_uri 列宽 500（init.sql:757），不能与 request_uri 的 255 混用 */
    public static final int ACCESS_URI_MAX = 500;
    /** username / operator_name 列宽（满足审查要求的 ≤64） */
    public static final int USERNAME_MAX = 50;
    /** ip 列宽 */
    public static final int IP_MAX = 50;
    /** required_perm 列宽 */
    public static final int REQUIRED_PERM_MAX = 100;
    /** service_name 列宽 */
    public static final int SERVICE_NAME_MAX = 100;
    /** request_id 列宽（SEC-018/N5 起三张日志表统一 varchar(64)） */
    public static final int REQUEST_ID_MAX = 64;
    /** user_agent 列宽 */
    public static final int USER_AGENT_MAX = 500;
    /** query_string 截断上限（列为 text，取安全值） */
    public static final int QUERY_STRING_MAX = 500;
    /** error_message 截断上限（列为 text，取安全值） */
    public static final int ERROR_MESSAGE_MAX = 1000;
    /** exception_type 列宽 */
    public static final int EXCEPTION_TYPE_MAX = 255;
    /** request_params 截断上限（列为 text 64KB，但无界入参曾把列表页/堆内存拖垮；详情有界足够排查） */
    public static final int REQUEST_PARAMS_MAX = 8000;
    /** error_msg 截断上限（列为 text） */
    public static final int ERROR_MSG_MAX = 2000;
    /** exception_message 截断上限（列为 text） */
    public static final int EXCEPTION_MESSAGE_MAX = 2000;
    /** stack_trace 截断上限（列为 longtext，理论上可入 MB 级堆栈；16KB 保留根因链路足够） */
    public static final int STACK_TRACE_MAX = 16000;
    /** 死信表 fail_reason 列宽 */
    public static final int FAIL_REASON_MAX = 1000;
    /** risk_level 列宽 */
    public static final int RISK_LEVEL_MAX = 16;
    /** resource_type / resource_id / trace_id 列宽 */
    public static final int RESOURCE_TYPE_MAX = 64;
    public static final int RESOURCE_ID_MAX = 64;
    public static final int TRACE_ID_MAX = 64;
    /** before_value / after_value 快照截断上限 */
    public static final int SNAPSHOT_MAX = 8000;

    private TruncateUtil() {
    }

    /**
     * 按 maxLength 截断字符串，null 直接返回 null（保持列可空语义）
     * // 增加代理对回退：截断点若落在增补字符（如 emoji）的
     * 高代理上，回退一位按码点边界截断，避免落库孤立代理被渲染成替换字符（U+FFFD）乱码
     */
    public static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        if (maxLength <= 0) {
            return "";
        }
        // maxLength 落在高代理上（低代理在 maxLength 位置）→ 回退一位保住完整码点
        if (Character.isHighSurrogate(value.charAt(maxLength - 1))) {
            return value.substring(0, maxLength - 1);
        }
        return value.substring(0, maxLength);
    }

    /**
     * // 按 UTF-8 字节数截断（MySQL text 列上限 65535 字节），
     * 回退到多字节序列边界，保证结果总是合法 UTF-8（不会出现半个汉字/孤立代理）。
     * 用于 message_body 等 text 字节列；varchar(n) 列按字符数算，仍用 {@link #truncate}。
     */
    public static String truncateUtf8Bytes(String value, int maxBytes) {
        if (value == null || value.isEmpty() || maxBytes <= 0) {
            return maxBytes <= 0 ? "" : value;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return value;
        }
        int cut = maxBytes;
        // 回退跳过 continuation bytes（10xxxxxx），使 cut 落在字符起始边界
        while (cut > 0 && (bytes[cut] & 0xC0) == 0x80) {
            cut--;
        }
        return new String(bytes, 0, cut, StandardCharsets.UTF_8);
    }
}
