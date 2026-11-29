// by [GLM] CHB
package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiPanelGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;
/**
 * BiPanelGroupMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiPanelGroupMapper {
/**
 * 对按ID 执行查询 操作。
 */
    BiPanelGroup selectById(@Param("id") Long id);
    /** 轻量元数据（不含 panel_style/panel_data/snapshot 大字段） // by [GLM] CHB */
/**
 * 对元数据按ID 执行查询 操作。
 */
    BiPanelGroup selectMetaById(@Param("id") Long id);
    /** 批量取大屏名称（替代循环 selectById 的 N+1） // by [GLM] CHB */
/**
 * 对名称按ID列表 执行查询 操作。
 */
    List<BiPanelGroup> selectNamesByIds(@Param("ids") List<Long> ids);
    /** 已发布看板对指定用户是否可读（只回 1，不取大字段） // by [GLM] CHB */
    /**
    * 对已发布按IDFor用户 执行判断存在 操作。
     *
    * @param id 参数。
     */
    int existsPublishedByIdForUser(@Param("id") Long id, @Param("userId") Long userId);
    /**
    * 对按Pid 执行查询 操作。
     *
    * @param pid 参数。
     */
    List<BiPanelGroup> selectByPid(@Param("pid") Long pid, @Param("keyword") String keyword);
/**
 * 对全部 执行查询 操作。
 */
    List<BiPanelGroup> selectAll(@Param("keyword") String keyword);
    /**
     * 目录树按操作人可见性过滤：草稿（非 published）仅创建者本人可见（admin/历史无主放行）；
     * 已发布按发布范围（SELECTED/ROLE/ROLE_GROUP 命中当前用户）可见，创建者/admin 恒可见；
     * folder 恒可见。 // by [GLM] CHB 草稿私有 + 发布范围收敛（问题：草稿应每人看到自己的）
     */
    List<BiPanelGroup> selectVisibleTree(@Param("keyword") String keyword,
/**
 * 对已发布For用户 执行查询 操作。
 */
                                         @Param("operatorName") String operatorName,
                                         @Param("userId") Long userId);
    List<BiPanelGroup> selectPublishedForUser(@Param("userId") Long userId);
    /**
    * 对已发布按IDFor用户 执行查询 操作。
     *
    * @param id 参数。
     */
    BiPanelGroup selectPublishedByIdForUser(@Param("id") Long id, @Param("userId") Long userId);
/**
 * 对发布Users按大屏ID 执行删除 操作。
 */
    int deletePublishUsersByPanelId(@Param("panelId") Long panelId);
    /**
    * 对发布用户 执行插入 操作。
     *
    * @param panelId 参数。
     */
    int insertPublishUser(@Param("panelId") Long panelId, @Param("userId") Long userId);
    /**
     * 批量插入发布用户名单（foreach 多值 INSERT，SEC-024）：替代 publish 三段循环里的逐条 insert。
     * 调用方保证 userIds 非空。 // by [GLM] CHB
     */
    int insertPublishUsers(@Param("panelId") Long panelId, @Param("userIds") List<Long> userIds);
    /** 删除大屏的角色/角色组发布目标（重新发布前调用） */
    // by [GLM] ZR
/**
 * 对发布Targets按大屏ID 执行删除 操作。
 */
    int deletePublishTargetsByPanelId(@Param("panelId") Long panelId);
    /** 插入一条角色/角色组发布目标 */
    // by [GLM] ZR
    /**
    * 对发布目标 执行插入 操作。
     *
    * @param id 参数。
    * @param panelId 参数。
    * @param targetType 参数。
     */
    int insertPublishTarget(@Param("id") Long id, @Param("panelId") Long panelId,
                            @Param("targetType") String targetType, @Param("targetId") Long targetId);
    /**
     * 批量插入角色/角色组发布目标（foreach 多值 INSERT，SEC-024）：id 由调用方在 Java 侧预生成。
     * 调用方保证 targets 非空。 // by [GLM] CHB
     */
    int insertPublishTargets(@Param("panelId") Long panelId, @Param("targets") List<PublishTargetRow> targets);
    /** 发布目标行载体（批量插入用）：id 为 Java 侧预生成的雪花 ID // by [GLM] CHB */
    class PublishTargetRow {
        private final Long id;
        private final String targetType;
        private final Long targetId;
        /**
        * 处理发布目标Row。
         *
        * @param id 参数。
        * @param targetType 参数。
         */
        public PublishTargetRow(Long id, String targetType, Long targetId) {
            this.id = id;
            this.targetType = targetType;
            this.targetId = targetId;
        }
        /**
        * 对ID 执行获取 操作。
         *
        * @return 结果。
         */
        public Long getId() {
            return id;
        }
        /**
        * 对目标Type 执行获取 操作。
         *
        * @return 结果。
         */
        public String getTargetType() {
            return targetType;
        }
        /**
        * 对目标ID 执行获取 操作。
         *
        * @return 结果。
         */
        public Long getTargetId() {
            return targetId;
        }
    }
    /** 发布用户名单（跨库联 sys_user 取账号/姓名） */
    // by [GLM] ZR
/**
 * 对发布用户名称 执行查询 操作。
 */
    List<Map<String, Object>> selectPublishUserNames(@Param("panelId") Long panelId);
    /** 发布角色/角色组名单（跨库联 sys_role / sys_role_group 取名称） */
    // by [GLM] ZR
    /**
    * 对发布目标名称 执行查询 操作。
     *
    * @param panelId 参数。
     */
    List<Map<String, Object>> selectPublishTargetNames(@Param("panelId") Long panelId,
            @Param("targetType") String targetType);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiPanelGroup entity);
/**
 * 对按ID 执行更新 操作。
 */
    int updateById(BiPanelGroup entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
/**
 * 对按Pid 执行统计 操作。
 */
    int countByPid(@Param("pid") Long pid);
    /**
     * 引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）。
     * 供 data-warehouse 通过服务调用查询引用关系，避免跨库直连。
     */
    // by CHB
/**
 * 对RefPanels按数据集 执行查询 操作。
 */
    List<Map<String, Object>> selectRefPanelsByDataset(@Param("datasetId") Long datasetId);
    /** 查询系统首页驾驶舱（is_home=1） */
    // by [GLM] ZR
/**
 * 对首页大屏 执行查询 操作。
 */
    BiPanelGroup selectHomePanel();
    /** 默认驾驶舱（系统内置已发布面板） */
    // by [GLM] ZR
/**
 * 对默认大屏 执行查询 操作。
 */
    BiPanelGroup selectDefaultPanel();
    /** 清除全部默认驾驶舱标记（设新默认前调用） */
    // by [GLM] ZR
/**
 * 对默认Flag 执行清空 操作。
 */
    int clearDefaultFlag();
    /** 统计用户的角色是否授过"数据大屏"菜单（path=/bi/dashboard），用于判定大屏管理者 */
    // by [GLM] ZR
/**
 * 对Dashboard编辑者授权 执行统计 操作。
 */
    int countDashboardEditorGrant(@Param("userId") Long userId);
    /** 清除所有首页标记（设置新首页前调用，保证全局唯一） */
    // by [GLM] ZR
/**
 * 对首页Flag 执行清空 操作。
 */
    int clearHomeFlag();
    /**
     * 同名唯一校验计数：大屏（panel）按创建者隔离（同名只在本人名下唯一，别人用过不阻塞）、
     * 文件夹（folder）同层级唯一；软删行（deleted=1）不占名；
     * createBy 传创建者（X-Username，为空则退回全局校验）；excludeId 传自身 id（重命名场景），创建场景传 null。
     * // by [GLM] ZR
     * // by [GLM] CHB 用户拍板：同名判定按人，不再全局唯一
     */
    int countNameConflict(@Param("excludeId") Long excludeId, @Param("name") String name,
                          @Param("nodeType") String nodeType, @Param("pid") Long pid,
                          @Param("createBy") String createBy);
}
