//@AI-GEN:2026-10-10 [MOD] by [GLM] CHB
package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiPanelGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;

@Mapper
public interface BiPanelGroupMapper {

    BiPanelGroup selectById(@Param("id") Long id);

    /** 轻量元数据（不含 panel_style/panel_data/snapshot 大字段） //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB */
    BiPanelGroup selectMetaById(@Param("id") Long id);

    /** 批量取大屏名称（替代循环 selectById 的 N+1） //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB */
    List<BiPanelGroup> selectNamesByIds(@Param("ids") List<Long> ids);

    /** 已发布看板对指定用户是否可读（只回 1，不取大字段） //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB */
    int existsPublishedByIdForUser(@Param("id") Long id, @Param("userId") Long userId);

    List<BiPanelGroup> selectByPid(@Param("pid") Long pid, @Param("keyword") String keyword);

    List<BiPanelGroup> selectAll(@Param("keyword") String keyword);

    /**
     * 目录树按操作人可见性过滤：草稿（非 published）仅创建者本人可见（admin/历史无主放行）；
     * 已发布按发布范围（SELECTED/ROLE/ROLE_GROUP 命中当前用户）可见，创建者/admin 恒可见；
     * folder 恒可见。 //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 草稿私有 + 发布范围收敛（问题：草稿应每人看到自己的）
     */
    List<BiPanelGroup> selectVisibleTree(@Param("keyword") String keyword,
                                         @Param("operatorName") String operatorName,
                                         @Param("userId") Long userId);

    List<BiPanelGroup> selectPublishedForUser(@Param("userId") Long userId);

    BiPanelGroup selectPublishedByIdForUser(@Param("id") Long id, @Param("userId") Long userId);

    int deletePublishUsersByPanelId(@Param("panelId") Long panelId);

    int insertPublishUser(@Param("panelId") Long panelId, @Param("userId") Long userId);

    /**
     * 批量插入发布用户名单（foreach 多值 INSERT，SEC-024）：替代 publish 三段循环里的逐条 insert。
     * 调用方保证 userIds 非空。 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
     */
    int insertPublishUsers(@Param("panelId") Long panelId, @Param("userIds") List<Long> userIds);

    /** 删除大屏的角色/角色组发布目标（重新发布前调用） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    int deletePublishTargetsByPanelId(@Param("panelId") Long panelId);

    /** 插入一条角色/角色组发布目标 */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    int insertPublishTarget(@Param("id") Long id, @Param("panelId") Long panelId,
                            @Param("targetType") String targetType, @Param("targetId") Long targetId);

    /**
     * 批量插入角色/角色组发布目标（foreach 多值 INSERT，SEC-024）：id 由调用方在 Java 侧预生成。
     * 调用方保证 targets 非空。 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
     */
    int insertPublishTargets(@Param("panelId") Long panelId, @Param("targets") List<PublishTargetRow> targets);

    /** 发布目标行载体（批量插入用）：id 为 Java 侧预生成的雪花 ID //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    class PublishTargetRow {
        private final Long id;
        private final String targetType;
        private final Long targetId;

        public PublishTargetRow(Long id, String targetType, Long targetId) {
            this.id = id;
            this.targetType = targetType;
            this.targetId = targetId;
        }

        public Long getId() {
            return id;
        }

        public String getTargetType() {
            return targetType;
        }

        public Long getTargetId() {
            return targetId;
        }
    }

    /** 发布用户名单（跨库联 sys_user 取账号/姓名） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    List<Map<String, Object>> selectPublishUserNames(@Param("panelId") Long panelId);

    /** 发布角色/角色组名单（跨库联 sys_role / sys_role_group 取名称） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    List<Map<String, Object>> selectPublishTargetNames(@Param("panelId") Long panelId, @Param("targetType") String targetType);

    int insert(BiPanelGroup entity);

    int updateById(BiPanelGroup entity);

    int deleteById(@Param("id") Long id);

    int countByPid(@Param("pid") Long pid);

    /**
     * 引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）。
     * 供 data-warehouse 通过服务调用查询引用关系，避免跨库直连。
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    List<Map<String, Object>> selectRefPanelsByDataset(@Param("datasetId") Long datasetId);

    /** 查询系统首页驾驶舱（is_home=1） */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    BiPanelGroup selectHomePanel();

    /** 默认驾驶舱（系统内置已发布面板） */
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    BiPanelGroup selectDefaultPanel();

    /** 清除全部默认驾驶舱标记（设新默认前调用） */
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    int clearDefaultFlag();

    /** 统计用户的角色是否授过"数据大屏"菜单（path=/bi/dashboard），用于判定大屏管理者 */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    int countDashboardEditorGrant(@Param("userId") Long userId);

    /** 清除所有首页标记（设置新首页前调用，保证全局唯一） */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    int clearHomeFlag();

    /**
     * 同名唯一校验计数：大屏（panel）按创建者隔离（同名只在本人名下唯一，别人用过不阻塞）、
     * 文件夹（folder）同层级唯一；软删行（deleted=1）不占名；
     * createBy 传创建者（X-Username，为空则退回全局校验）；excludeId 传自身 id（重命名场景），创建场景传 null。
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR
     * //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 用户拍板：同名判定按人，不再全局唯一
     */
    int countNameConflict(@Param("excludeId") Long excludeId, @Param("name") String name,
                          @Param("nodeType") String nodeType, @Param("pid") Long pid,
                          @Param("createBy") String createBy);
}
