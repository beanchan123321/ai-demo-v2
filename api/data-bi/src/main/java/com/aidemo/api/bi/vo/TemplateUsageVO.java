//@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
package com.aidemo.api.bi.vo;

import com.aidemo.api.bi.entity.BiTemplateUsage;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.time.LocalDateTime;

/**
 * 模板使用记录 VO — 模板详情页"使用用户"列表行。
 */
@Data
public class TemplateUsageVO {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    /** 用户名 */
    private String username;

    /** 姓名 */
    private String realName;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;

    /** 生成的大屏名称（联查 bi_panel_group，大屏已删除时为提示文案） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    private String panelName;

    /** 使用时间（= 记录创建时间，前端表格绑定 createTime） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    private LocalDateTime createTime;

    /** 使用时间 */
    private LocalDateTime usedAt;

    public static TemplateUsageVO fromEntity(BiTemplateUsage entity) {
        TemplateUsageVO vo = new TemplateUsageVO();
        BeanUtils.copyProperties(entity, vo);
        vo.setCreateTime(entity.getCreateTime());
        vo.setUsedAt(entity.getCreateTime());
        return vo;
    }
}
