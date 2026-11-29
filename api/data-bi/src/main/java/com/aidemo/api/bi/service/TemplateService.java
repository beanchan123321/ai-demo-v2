package com.aidemo.api.bi.service;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.TemplateRequest;
import com.aidemo.api.bi.vo.TemplateUsageVO;
import com.aidemo.api.bi.vo.TemplateVO;
import java.util.List;
/**
 * TemplateService：业务服务接口。
 */
public interface TemplateService {
/**
 * 对目标数据 执行列出 操作。
 */
    List<TemplateVO> list();
/**
 * 对按ID 执行获取 操作。
 */
    TemplateVO getById(Long id);
    /**
     * 保存模板（新增或更新）。
     * // by [GLM] CHB 等保遗留 #6：更新分支校验模板归属（同 delete 口径）；
     * 新增分支从 sourcePanelId 复制画布时校验源大屏写权限（同 export-template 口径）；
     * // by [GLM] CHB COD-AUTH：create_by 只取网关注入操作人（缺失 401），
     * 不再回退 request.getCreateBy()，杜绝请求体伪造归属。
     */
    TemplateVO save(TemplateRequest request, String operatorName);
    // by [GLM] ZR
    // by [GLM] CHB 导入模板支持指定分类（ops/overview/monitor，空=未分类）
    /**
    * 对从打包 执行导入 操作。
     *
    * @param file 参数。
    * @param createBy 参数。
     */
    TemplateVO importFromZip(org.springframework.web.multipart.MultipartFile file, String createBy, String category);
    // by [GLM] ZR
    /**
    * 处理use模板。
     *
    * @param templateId 参数。
    * @param userId 参数。
    * @param username 参数。
    * @param realName 参数。
     */
    PanelVO useTemplate(Long templateId, Long userId, String username, String realName, String panelName);
    /**
     * 查询模板使用记录。
     * // by [GLM] CHB COD-AUTH：使用清单暴露由模板生成的面板名，
     * 仅模板创建者（admin/历史无主同写口径）可查，operatorName 为网关注入操作人。
     */
    List<TemplateUsageVO> listUsages(Long templateId, String operatorName);
    /**
     * 删除模板。
     * // by [GLM] CHB P0-4：保留"系统模板不可删"守卫，另加创建者归属——
     * 仅创建者本人或 admin 可删（历史无主模板 createBy 为空则放行）。
     */
    void delete(Long id, String operatorName);
    /**
     * 应用模板到大屏（覆写大屏画布）。
     * // by [GLM] CHB P0-4 IDOR（COD-GEN-11）：应用前校验目标大屏写权限
     * （创建者本人或 admin），防越权覆写他人大屏。
     */
    void applyToPanel(Long templateId, Long panelId, String operatorName);
}
