//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
package com.aidemo.api.bi.vo;

import com.aidemo.api.bi.entity.BiPanelLink;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.time.LocalDateTime;

@Data
public class LinkVO {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;

    private String token;

    private Boolean contextReady;

    private Integer valid;
    private Integer enablePwd;
    /** 是否已设置访问密码（【等保2.0】密码哈希不回传前端，编辑时留空表示保持不变） */
    private Boolean pwdSet;
    private String linkUrl;
    private LocalDateTime expireTime;
    private LocalDateTime createTime;

    public static LinkVO fromEntity(BiPanelLink entity) {
        LinkVO vo = new LinkVO();
        BeanUtils.copyProperties(entity, vo);
        vo.setContextReady(entity.getContextSnapshot() != null && !entity.getContextSnapshot().isBlank());
        vo.setPwdSet(entity.getPwd() != null && !entity.getPwd().isBlank());
        return vo;
    }
}
