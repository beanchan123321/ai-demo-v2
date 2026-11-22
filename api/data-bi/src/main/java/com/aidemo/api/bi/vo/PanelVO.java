//@AI-GEN:2026-10-10 [MOD] by [GLM] CHB
package com.aidemo.api.bi.vo;

import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.entity.BiPanelDesign;
import com.aidemo.api.bi.entity.BiPanelGroup;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class PanelVO {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String name;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long pid;
    private Integer level;
    private String nodeType;
    private String panelStyle;
    private String panelData;
    private String snapshot;
    private String status;
    private String publishScope;
    /** 是否系统首页驾驶舱: 1=首页 */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    private Integer isHome;

    /** 默认驾驶舱标记（1=系统内置默认驾驶舱） //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
    private Integer isDefault;

    private String createBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 当前操作人是否可编辑（创建者本人/admin/历史无主大屏）：列表与详情回传，前端据此隐藏写操作入口
     * //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 草稿私有/编辑入口收敛（与 PanelServiceImpl#assureWriteAccess 同口径） */
    private Boolean canEdit;

    /** 当前用户生效首页的来源：USER/ROLE_GROUP/ROLE/GLOBAL/DEFAULT（仅 /panel/home 回传）
     * //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 区分"我的首页"与继承来的首页（个人绑定删掉后可能降级命中同一条全局首页） */
    private String homeSource;

    /** 当前用户个人首页绑定的大屏 ID（USER 作用域，未设置为 null；与 homeSource 配合判断"是否我的首页"）
     * //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 个人绑定存在但无权查看时仍回传，前端据此准确显示「取消我的首页」
     * 而不是按实际首页误判 */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long personalHomeId;

    private List<PanelVO> children;
    private List<ChartVO> charts;
    private List<BiPanelDesign> designs;

    public static PanelVO fromEntity(BiPanelGroup entity) {
        PanelVO vo = new PanelVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
