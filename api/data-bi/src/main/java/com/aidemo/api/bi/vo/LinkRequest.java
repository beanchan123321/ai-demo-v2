// by [GLM] CHB
package com.aidemo.api.bi.vo;
import lombok.Data;
/**
 * LinkRequest：请求参数对象。
 */
@Data
public class LinkRequest {
    private Long panelId;
    private Integer valid;
    private Integer enablePwd;
    /** 访问密码明文（仅在服务端保存前存在，落库为 BCrypt 哈希）；编辑时留空表示保持原密码 */
    private String pwd;
    /** 【等保2.0】链接有效期（天）：不传默认 30，上限 90；链接到期后公开访问自动拒绝 */
    private Integer expireDays;
}
