//@AI-GEN:2026-10-10 [MOD] by [GLM] CHB
package com.aidemo.api.bi.service;

import com.aidemo.api.bi.vo.HomeScopeRequest;
import com.aidemo.api.bi.vo.HomeScopeVO;
import com.aidemo.api.bi.vo.PanelRequest;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.PublishRequest;
import java.util.List;

public interface PanelService {

    /**
     * 获取大屏目录树（按操作人可见性过滤）。
     * //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 草稿私有（每人只见自己的草稿）+ 已发布按发布范围收敛；
     * 节点回传 canEdit（创建者本人/admin/历史无主），前端据此隐藏写操作入口。
     */
    List<PanelVO> tree(String keyword, String operatorName, Long userId);

    /** 归属判定（写口径，与 assureWriteAccess 同源）：仅创建者本人 / 历史无主大屏可编辑（admin 不豁免，//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB） */
    boolean isEditableBy(String createBy, String operatorName);

    /**
     * 草稿读私有校验：非 published 的 panel 仅创建者本人（admin/历史无主放行）可读，
     * 其余 403「看板不存在或无权查看」（不存在/非 panel/已发布 均 no-op）。
     * //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 封编辑器 URL 直达读他人草稿
     */
    void assureDraftReadAccess(Long id, String operatorName);

    /**
     * 获取大屏详情（含图表列表 + 组件布局）。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：编辑器装载补草稿读私有校验
     * （published 所有人可读、草稿仅创建者），防新增调用方绕过控制器守卫直读草稿画布。
     */
    PanelVO getById(Long id, String operatorName);

    /** 创建大屏/文件夹（operatorName 来自网关注入操作人，写入 create_by 作为所有权凭据） */
    void save(PanelRequest request, String operatorName);

    /** 更新大屏（画布样式/布局/名称/状态；先做所有权校验） */
    void update(Long id, PanelRequest request, String operatorName);

    /**
     * 轻量改名：只 UPDATE name/update_by/update_time（跳过 update 的画布大字段重写），
     * 名称冲突校验与所有权校验口径同 update。 //@AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题16）
     */
    void renamePanel(Long id, String name, String operatorName);

    /**
     * 保存已发布看板的图表后同步刷新发布冻结内容（scope 沿用现有发布范围记录）；
     * 未发布/不存在的看板 no-op。解决发布后新增/改动图表不在冻结内容导致查看端 403。
     * //@AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题31）
     */
    void refreshPublishedContent(Long panelId);

    /** 删除大屏（级联删除 chart_view + panel_design；先做所有权校验） */
    void delete(Long id, String operatorName);

    /** 【等保2.0】大屏写操作所有权校验：仅创建者本人（或超管、历史无主大屏）可修改/删除 */
    void assureWriteAccess(Long id, String operatorName);

    /** 设为默认驾驶舱（系统内置）：清其它标记、要求已发布；先做所有权校验（等同 publish） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    void setDefaultPanel(Long id, String operatorName);

    /** 取消默认驾驶舱；先做所有权校验（等同 publish） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    void unsetDefaultPanel(Long id, String operatorName);

    /** 设为系统首页驾驶舱（清除原首页标记，要求大屏已发布）；先做所有权校验（等同 publish） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    void setHomePanel(Long id, String operatorName);

    /** 查询当前用户可见的系统首页驾驶舱，未设置或无权限时返回 null（前端回退默认首页） */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    PanelVO getHomePanelForUser(Long userId);

    /**
     * 按作用域设置首页驾驶舱：GLOBAL 走 is_home；ROLE_GROUP/USER 写绑定表（个人>角色组>全局）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB：改全局/角色组/他人个人首页等同 publish，先做所有权校验；
     * 仅 USER 作用域绑定本人（个人偏好）免大屏归属校验，保持自助设置个人首页能力。
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    void setHomeScope(Long panelId, HomeScopeRequest request, Long operatorUserId, String operatorName);

    /**
     * 查询全部首页作用域绑定（管理页展示）。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：读路径按大屏创建者隔离——
     * 仅返回绑定大屏可由 operator 编辑（isEditableBy）的记录，他人面板的绑定不再回传。
     */
    List<HomeScopeVO> listHomeScopes(String operatorName);

    /**
     * 解除作用域首页绑定（USER 仅允许本人解除自身绑定；ROLE_GROUP 先反查绑定大屏并校验归属）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    void deleteHomeScope(String scopeType, Long scopeId, Long operatorUserId, String operatorName);

    /** 当前登录用户获准查看的已发布看板列表 */
    List<PanelVO> listPublishedForUser(Long userId);

    /** 按当前登录用户权限获取已发布看板详情（发布态读冻结内容） */
    PanelVO getPublishedForUser(Long id, Long userId);

    /**
     * 草稿/发布分离：以发布冻结内容覆盖实体大字段（panel_data/panel_style/snapshot）。
     * 返回冻结的图表配置列表（无冻结内容/历史发布时返回 null，调用方回退实时行）。
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
     */
    List<com.aidemo.api.bi.entity.BiChartView> applyPublishedContent(com.aidemo.api.bi.entity.BiPanelGroup entity);

    /**
     * 读取发布冻结的图表配置（无冻结内容/历史发布时回退实时行；冻结中不存在的图表返回 null）。
     * 发布态图表数据端点使用。 //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
     */
    com.aidemo.api.bi.vo.ChartVO getPublishedChartVO(Long panelId, Long chartId);

    /** 校验当前登录用户能否通过管理接口读取该看板 */
    void ensurePanelReadAccess(Long id, Long userId);

    /** 校验旧图表数据接口请求与已发布看板内的持久化图表及数据集一致 */
    void ensurePublishedChartDataAccess(Long panelId, Long chartId, Long datasetId, Long userId);

    /** 校验当前用户是否获准访问已发布看板 */
    void ensurePublishedAccess(Long id, Long userId);

    /**
     * 发布大屏并绑定发布范围。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：发布属写操作，先做大屏所有权校验（创建者/admin）
     */
    void publish(Long id, PublishRequest request, String operatorName);

    /** 取消发布 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：取消发布属写操作，先做大屏所有权校验 */
    void unpublish(Long id, String operatorName);


    /** 查询大屏发布范围与授权名单（用户/角色/角色组，跨库名称联查） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    java.util.Map<String, Object> getPublishInfo(Long panelId);

    /**
     * 引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）。
     * 供 data-warehouse 通过服务调用查询引用关系与删除拦截，避免跨库直连 data_bi。
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    List<java.util.Map<String, Object>> listRefPanelsByDataset(Long datasetId);
}
