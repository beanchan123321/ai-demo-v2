package com.aidemo.api.bi.service;

import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.TemplateRequest;
import com.aidemo.api.bi.vo.TemplateUsageVO;
import com.aidemo.api.bi.vo.TemplateVO;

import java.util.List;

public interface TemplateService {

    List<TemplateVO> list();

    TemplateVO getById(Long id);

    /**
     * 保存模板（新增或更新）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：更新分支校验模板归属（同 delete 口径）；
     * 新增分支从 sourcePanelId 复制画布时校验源大屏写权限（同 export-template 口径）；
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：create_by 只取网关注入操作人（缺失 401），
     * 不再回退 request.getCreateBy()，杜绝请求体伪造归属。
     */
    TemplateVO save(TemplateRequest request, String operatorName);

    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 导入模板支持指定分类（ops/overview/monitor，空=未分类）
    TemplateVO importFromZip(org.springframework.web.multipart.MultipartFile file, String createBy, String category);

    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    PanelVO useTemplate(Long templateId, Long userId, String username, String realName, String panelName);

    /**
     * 查询模板使用记录。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：使用清单暴露由模板生成的面板名，
     * 仅模板创建者（admin/历史无主同写口径）可查，operatorName 为网关注入操作人。
     */
    java.util.List<TemplateUsageVO> listUsages(Long templateId, String operatorName);

    /**
     * 删除模板。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：保留"系统模板不可删"守卫，另加创建者归属——
     * 仅创建者本人或 admin 可删（历史无主模板 createBy 为空则放行）。
     */
    void delete(Long id, String operatorName);

    /**
     * 应用模板到大屏（覆写大屏画布）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR（COD-GEN-11）：应用前校验目标大屏写权限
     * （创建者本人或 admin），防越权覆写他人大屏。
     */
    void applyToPanel(Long templateId, Long panelId, String operatorName);
}
