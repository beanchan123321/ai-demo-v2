package com.aidemo.api.bi.vo;
import com.aidemo.api.bi.entity.BiPanelShare;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import lombok.Data;
import org.springframework.beans.BeanUtils;
import java.time.LocalDateTime;
/**
 * ShareVO：视图对象。
 */
@Data
public class ShareVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;
    private String targetType;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long targetId;
    private String targetName;
    private LocalDateTime createTime;
    /**
    * 处理从Entity。
     *
    * @return 结果。
     */
    public static ShareVO fromEntity(BiPanelShare entity) {
        ShareVO vo = new ShareVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
