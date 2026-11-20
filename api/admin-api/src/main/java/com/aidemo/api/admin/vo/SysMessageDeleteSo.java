package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 系统消息删除请求体：勾选删除与行内单条删除共用（单条删除即 ids 只有一个元素）。
 *
 * <p>删除只作用于当前登录用户自己的消息，user_id 由服务端从网关注入的可信身份解析，
 * 请求体不接受 user_id，避免越权删他人消息。</p>
 */
@Data
@Schema(description = "系统消息删除请求")
public class SysMessageDeleteSo {

    @Schema(description = "待删除的消息 ID 列表（单条删除时只传一个）")
    @NotEmpty(message = "请选择要删除的消息")
    @Size(max = 200, message = "单次最多删除 200 条消息")
    private List<Long> ids;
}
