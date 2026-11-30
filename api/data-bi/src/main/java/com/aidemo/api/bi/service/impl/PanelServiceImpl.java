// by [GLM] CHB - Sonar S3776/S1192/S8491：publish/getHomePanelForUser/setHomeScope/resolvePublishTargets 拆分，
// 重复字面量常量化，悬挂 Javadoc 归位 tryHomePanel（语义不变）
// by [GLM] CHB 读路径 IDOR 收口（COD-AUTH）：getById 补草稿读私有校验、
// listHomeScopes 按大屏创建者隔离、save/setHomeScope 身份口径收紧（operator 缺失 401，杜绝 "null" 字面量 create_by）
package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiPanelPublished;
import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.entity.BiPanelDesign;
import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelHomeScope;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelDesignMapper;
import com.aidemo.api.bi.mapper.BiPanelFilterMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper.PublishTargetRow;
import com.aidemo.api.bi.mapper.BiPanelHomeScopeMapper;
import com.aidemo.api.bi.mapper.BiPanelLinkMapper;
import com.aidemo.api.bi.mapper.BiPanelPublishedMapper;
import com.aidemo.api.bi.mapper.BiPanelShareMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.HomeScopeRequest;
import com.aidemo.api.bi.vo.HomeScopeVO;
import com.aidemo.api.bi.vo.PanelRequest;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.PublishRequest;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import com.aidemo.common.util.SqlLikeEscape;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;
    /**
     * 大屏驾驶舱应用服务：目录树、草稿/发布分离、发布范围、首页三级解析与权限收口。
     */
@Slf4j
@Service
@RequiredArgsConstructor
public class PanelServiceImpl implements PanelService {
    // by [GLM] CHB Sonar S1192/S1213：重复字面量提取常量（节点类型/发布状态/范围/JSON 键）并上移至类头
    /** 冻结/回读发布内容共用；注册 JavaTimeModule 保证 LocalDateTime 序列化兼容 */
    private static final com.fasterxml.jackson.databind.ObjectMapper PUBLISHED_CONTENT_MAPPER =
            new com.fasterxml.jackson.databind.ObjectMapper()
                    .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
    private static final String NODE_TYPE_PANEL = "panel";
    private static final String STATUS_PUBLISHED = "published";
    private static final String KEY_SNAPSHOT = "snapshot";
    private static final String KEY_PANEL_DATA = "panelData";
    private static final String KEY_PANEL_STYLE = "panelStyle";
    private static final String KEY_CHARTS = "charts";
    private static final String SCOPE_ALL = "ALL";
    private static final String SCOPE_SELECTED = "SELECTED";
    private static final String SCOPE_ROLE = "ROLE";
    private static final String SCOPE_ROLE_GROUP = "ROLE_GROUP";
    private static final String SCOPE_GLOBAL = "GLOBAL";
    private static final String SCOPE_USER = "USER";
    private static final String HOME_SOURCE_USER = "USER";
    private static final String HOME_SOURCE_ROLE = "ROLE";
    private static final String HOME_SOURCE_ROLE_GROUP = "ROLE_GROUP";
    private static final String HOME_SOURCE_GLOBAL = "GLOBAL";
    /** 默认首页来源标注：系统内置驾驶舱兜底。 */
    private static final String HOME_SOURCE_DEFAULT = "DEFAULT";
    /** 新建大屏默认画布样式。 */
    private static final String DEFAULT_PANEL_STYLE =
            "{\"width\":1920,\"height\":1080,\"backgroundColor\":\"#131e3a\",\"theme\":\"dark\"}";
    /** HTTP 401：未登录或身份无效。 */
    private static final int UNAUTHORIZED = 401;
    /** HTTP 403：已登录但无权限。 */
    private static final int FORBIDDEN = 403;
    /** HTTP 400：请求参数非法。 */
    private static final int BAD_REQUEST = 400;
    private final BiPanelGroupMapper panelGroupMapper;
    private final BiChartViewMapper chartViewMapper;
    private final BiPanelPublishedMapper panelPublishedMapper;
    private final BiPanelDesignMapper panelDesignMapper;
    private final BiPanelLinkMapper linkMapper;
    private final BiPanelShareMapper shareMapper;
    private final BiPanelFilterMapper filterMapper;
    // by [GLM] ZR（首页作用域绑定）
    private final BiPanelHomeScopeMapper homeScopeMapper;
    /**
     * 查询大屏目录树，可按关键词过滤。
     * // by [GLM] CHB 按操作人可见性过滤（草稿私有 + 发布范围收敛），
     * 并为每个节点回传 canEdit（创建者本人/admin/历史无主），前端据此隐藏写操作入口。
     */
    @Override
    public List<PanelVO> tree(String keyword, String operatorName, Long userId) {
        log.info("[tree] 查询大屏目录树, keyword={}, operator={}, userId={}", keyword, operatorName, userId);
        // by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        List<BiPanelGroup> all = panelGroupMapper.selectVisibleTree(
                SqlLikeEscape.escape(keyword), operatorName, userId);
        List<PanelVO> tree = buildTree(all, 0L);
        markCanEdit(tree, operatorName);
        log.debug("[tree] 目录树查询完成, keyword={}, 节点数={}", keyword, tree.size());
        return tree;
    }
    /**
     * 归属判定（写口径）：仅创建者本人可编辑。
     * // by [GLM] CHB 用户拍板：admin 不再豁免写操作——驾驶舱（含已发布/草稿）
     * 仅创建者可改删，admin 视同普通用户（对他人看板仅保留可见、预览与个人首页自助）。
     * // by [GLM] CHB 用户拍板取消"历史无主放行"（实测 26 无 create_by 空行）：
     * 空 create_by 不再人人可编辑，无主行 fail-closed（隐藏、不可写，仅可 SQL 处置）。
     * // by [GLM] CHB COD-AUTH：双方 trim + 非空白判定（单一归属判定源，
     * 消除空白字符串两侧相等即放行的边角），全模块归属比较统一走本方法。
     */
    @Override
    public boolean isEditableBy(String createBy, String operatorName) {
        if (createBy == null || operatorName == null) {
            return false;
        }
        String owner = createBy.trim();
        String operator = operatorName.trim();
        return !owner.isEmpty() && !operator.isEmpty() && owner.equals(operator);
    }
    /** 递归回填 canEdit // by [GLM] CHB */
    private void markCanEdit(List<PanelVO> nodes, String operatorName) {
        for (PanelVO vo : nodes) {
            vo.setCanEdit(isEditableBy(vo.getCreateBy(), operatorName));
            if (vo.getChildren() != null && !vo.getChildren().isEmpty()) {
                markCanEdit(vo.getChildren(), operatorName);
            }
        }
    }
    /**
     * 草稿读私有：非 published 的 panel 仅创建者本人可读，其余 403 防枚举。
     * // by [GLM] CHB 封编辑器 URL 直达读他人草稿
     * // by [GLM] CHB admin 草稿可见豁免取消（草稿严格私有，每人只见自己的）
     */
    @Override
    public void assureDraftReadAccess(Long id, String operatorName) {
        BiPanelGroup meta = panelGroupMapper.selectMetaById(id);
        boolean isDraftPanel = meta != null && NODE_TYPE_PANEL.equals(meta.getNodeType())
                && !STATUS_PUBLISHED.equalsIgnoreCase(meta.getStatus());
        if (!isDraftPanel) {
            return;
        }
        if (!isEditableBy(meta.getCreateBy(), operatorName)) {
            log.warn("【数据安全】草稿读拦截: operator={}, owner={}, panelId={}", operatorName, meta.getCreateBy(), id);
            throw new BusinessException(FORBIDDEN, "看板不存在或无权查看");
        }
    }
    /**
     * 根据 ID 查询大屏详情，包含图表列表和组件布局。
     * // by [GLM] CHB COD-AUTH：编辑器装载补草稿读私有校验——
     * published 面板所有人可读（assureDraftReadAccess no-op），草稿仅创建者可读；
     * 防新增调用方绕过控制器守卫直读他人草稿画布/图表配置。调用方现状：
     * PanelController#detail（原控制器级校验收编入此）、PanelController#export-template（此前已 assureWriteAccess）。
     */
    @Override
    public PanelVO getById(Long id, String operatorName) {
        log.info("[getById] 查询大屏详情, id={}", id);
        assureDraftReadAccess(id, operatorName);
        BiPanelGroup entity = panelGroupMapper.selectById(id);
        if (entity == null) {
            log.error("[getById] 大屏不存在, id={}", id);
            throw new BusinessException("驾驶舱不存在");
        }
        PanelVO vo = PanelVO.fromEntity(entity);
        // 加载图表列表
        List<BiChartView> charts = chartViewMapper.selectByPanelId(id);
        vo.setCharts(charts.stream().map(ChartVO::fromEntity).collect(Collectors.toList()));
        // 加载组件布局
        List<BiPanelDesign> designs = panelDesignMapper.selectByPanelId(id);
        vo.setDesigns(designs);
        log.debug("[getById] 大屏详情查询完成, id={}, 图表数={}, 布局数={}", id, vo.getCharts().size(), vo.getDesigns().size());
        return vo;
    }
    /**
     * 查询当前登录用户获准查看的已发布看板。列表仅返回卡片展示字段。
     */
    @Override
    public List<PanelVO> listPublishedForUser(Long userId) {
        requireAuthenticatedUser(userId);
        List<BiPanelGroup> entities = panelGroupMapper.selectPublishedForUser(userId);
        // 草稿/发布分离：已发布卡片快照取冻结版 // by [GLM] ZR
        List<Long> ids = entities.stream().map(BiPanelGroup::getId).toList();
        Map<Long, BiPanelPublished> blobMap;
        if (ids.isEmpty()) {
            blobMap = Map.of();
        } else {
            blobMap = panelPublishedMapper.selectByPanelIds(ids).stream()
                    .collect(Collectors.toMap(BiPanelPublished::getPanelId, pp -> pp));
        }
        return entities.stream()
                .map(entity -> toPublishedCard(entity, blobMap))
                .toList();
    }

    /** 已发布卡片 VO 组装：清空大字段并回填冻结快照。 */
    private static PanelVO toPublishedCard(BiPanelGroup entity, Map<Long, BiPanelPublished> blobMap) {
        PanelVO vo = PanelVO.fromEntity(entity);
        vo.setPanelStyle(null);
        vo.setPanelData(null);
        BiPanelPublished pp = blobMap.get(entity.getId());
        if (pp != null) {
            try {
                String frozenSnapshot = PUBLISHED_CONTENT_MAPPER.readTree(pp.getContent())
                        .path(KEY_SNAPSHOT).asText(null);
                if (frozenSnapshot != null) {
                    vo.setSnapshot(frozenSnapshot);
                }
            } catch (Exception ignore) {
                // 快照覆盖失败保持原值 // by [Codex] Sonar S1166：空捕获补 debug 日志
                log.debug("[toPublishedCard] 发布快照解析失败, panelId={}", entity.getId());
            }
        }
        return vo;
    }
    /**
     * 按当前登录用户授权查询已发布看板详情；未授权与不存在统一拒绝，避免枚举看板。
     */
    @Override
    public PanelVO getPublishedForUser(Long id, Long userId) {
        requireAuthenticatedUser(userId);
        BiPanelGroup entity = panelGroupMapper.selectPublishedByIdForUser(id, userId);
        if (entity == null) {
            throw new BusinessException(FORBIDDEN, "看板不存在或无权查看");
        }
        // 草稿/发布分离：发布态读冻结内容（面板大字段+图表配置），保存草稿不影响查看端 // by [GLM] ZR
        List<BiChartView> charts = applyPublishedContent(entity);
        if (charts == null) {
            charts = chartViewMapper.selectByPanelId(id);
        }
        PanelVO vo = PanelVO.fromEntity(entity);
        vo.setCharts(charts.stream().map(ChartVO::fromEntity).collect(Collectors.toList()));
        vo.setDesigns(panelDesignMapper.selectByPanelId(id));
        return vo;
    }
    @Override
    public void ensurePanelReadAccess(Long id, Long userId) {
        loadReadablePanelMeta(id, userId);
    }
    /**
     * 读取看板元数据并完成可读性判定。
     * // by [GLM] CHB
     * 原实现 ensurePanelReadAccess + ensurePublishedChartDataAccess 各查一次 selectById（整行含 panel_data/snapshot），
     * 图表取数热路径每请求重复 2-3 次；改为轻量行 + 只回 1 的授权判定，且两条守卫共用同一次查询。
     */
    private BiPanelGroup loadReadablePanelMeta(Long id, Long userId) {
        requireAuthenticatedUser(userId);
        BiPanelGroup panel = panelGroupMapper.selectMetaById(id);
        if (panel == null) {
            throw new BusinessException(FORBIDDEN, "看板不存在或无权查看");
        }
        boolean isPublishedPanel = NODE_TYPE_PANEL.equals(panel.getNodeType())
                && STATUS_PUBLISHED.equalsIgnoreCase(panel.getStatus());
        if (isPublishedPanel && panelGroupMapper.existsPublishedByIdForUser(id, userId) == 0) {
            throw new BusinessException(FORBIDDEN, "看板不存在或无权查看");
        }
        return panel;
    }
    @Override
    public void ensurePublishedChartDataAccess(Long panelId, Long chartId, Long datasetId, Long userId) {
        BiPanelGroup panel = loadReadablePanelMeta(panelId, userId);
        if (!STATUS_PUBLISHED.equalsIgnoreCase(panel.getStatus())) {
            return;
        }
        // 大屏管理者（角色授过"数据大屏"菜单，可进编辑器）编辑已发布大屏时，
        // 新增/换绑数据集的图表尚未入库（chartId 为空或不匹配），放行其预览查询；
        // 普通查看者仍要求图表与数据集均已绑定在该已发布看板上。
        // by [GLM] ZR
        if (panelGroupMapper.countDashboardEditorGrant(userId) > 0) {
            return;
        }
        BiChartView chart = null;
        if (chartId != null) {
            chart = chartViewMapper.selectById(chartId);
        }
        if (chart == null || !panelId.equals(chart.getPanelId())
                || !Objects.equals(datasetId, chart.getTableId())) {
            throw new BusinessException(FORBIDDEN, "图表或数据集不属于该已发布看板");
        }
    }
    @Override
    public void ensurePublishedAccess(Long id, Long userId) {
        requireAuthenticatedUser(userId);
        if (panelGroupMapper.selectPublishedByIdForUser(id, userId) == null) {
            throw new BusinessException(FORBIDDEN, "看板不存在或无权查看");
        }
    }
    private static void requireAuthenticatedUser(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(UNAUTHORIZED, "未登录或用户身份无效");
        }
    }
    /**
     * 写路径操作人身份强制：operatorName 缺失即 401，杜绝 create_by 落 NULL/空或字面量 "null"。
     * // by [GLM] CHB COD-AUTH 身份口径统一（原 create_by 可能成无主行）
     */
    private static String requireOperatorName(String operatorName) {
        if (operatorName == null || operatorName.isBlank()) {
            throw new BusinessException(UNAUTHORIZED, "未登录或缺少用户身份");
        }
        return operatorName;
    }
    /**
     * 创建大屏（含文件夹或画布），自动计算层级和默认样式。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] CHB COD-AUTH：create_by 是所有权凭据，operator 缺失 401（不再落无主行）
    /**
    * 对目标数据 执行保存 操作。
     *
    * @param request 参数。
     */
    public void save(PanelRequest request, String operatorName) {
        log.info("[save] 创建大屏, name={}, nodeType={}, operator={}",
                request.getName(), request.getNodeType(), operatorName);
        final String operator = requireOperatorName(operatorName);
        BiPanelGroup entity = new BiPanelGroup();
        entity.setId(IdUtil.nextId());
        entity.setName(request.getName());
        long pid = 0L;
        if (request.getPid() != null) {
            pid = request.getPid();
        }
        entity.setPid(pid);
        String nodeType = NODE_TYPE_PANEL;
        if (request.getNodeType() != null) {
            nodeType = request.getNodeType();
        }
        entity.setNodeType(nodeType);
        // 【等保2.0】记录创建者（网关注入操作人），作为写操作所有权凭据
        entity.setCreateBy(operator);
        entity.setUpdateBy(operator);
        // 计算 level
        if (entity.getPid() > 0) {
            BiPanelGroup parent = panelGroupMapper.selectMetaById(entity.getPid());
            int level = 1;
            if (parent != null) {
                level = parent.getLevel() + 1;
            }
            entity.setLevel(level);
        } else {
            entity.setLevel(1);
        }
        // 默认画布样式
        if (NODE_TYPE_PANEL.equals(entity.getNodeType())) {
            String panelStyle = DEFAULT_PANEL_STYLE;
            if (request.getPanelStyle() != null) {
                panelStyle = request.getPanelStyle();
            }
            entity.setPanelStyle(panelStyle);
            String panelData = "[]";
            if (request.getPanelData() != null) {
                panelData = request.getPanelData();
            }
            entity.setPanelData(panelData);
            entity.setSnapshot(request.getSnapshot());
            entity.setStatus("draft");
            entity.setPublishScope("ALL");
        }
        // 同名唯一校验（按创建者隔离：同一人名下唯一）：大屏 / 文件夹（软删不占名） // by [GLM] ZR
        // by [GLM] CHB 用户拍板：同名判定按人，别人已用不阻塞本人
        assertNameUnique(null, entity.getName(), entity.getNodeType(), entity.getPid(), entity.getCreateBy());
        panelGroupMapper.insert(entity);
        log.info("[save] 大屏创建完成, panelId={}, name={}", entity.getId(), entity.getName());
    }
    /**
     * 【 // by [GLM] ZR】同名唯一校验：大屏（panel）按创建者隔离（同一人名下唯一，
     * 别人已用的名称不阻塞本人）、文件夹（folder）同层级唯一；软删行不占名。
     * createBy 传该节点的创建者（重命名取库内 create_by，创建取当前操作人），为空退回全局校验；
     * 创建时 excludeId 传 null，重命名时传自身 id。
     * // by [GLM] CHB 用户拍板：同名判定按人，不再全局唯一
     */
    private void assertNameUnique(Long excludeId, String name, String nodeType, Long pid, String createBy) {
        String trimmed = "";
        if (name != null) {
            trimmed = name.trim();
        }
        if (trimmed.isEmpty()) {
            throw new BusinessException("驾驶舱名称不能为空");
        }
        if (panelGroupMapper.countNameConflict(excludeId, trimmed, nodeType, pid, createBy) > 0) {
            throw new BusinessException("名称「" + trimmed + "」已被您创建的其他驾驶舱使用，请更换后重试");
        }
    }
    /**
     * 【等保2.0】大屏写操作所有权校验：仅创建者本人（或历史无主大屏）可修改/删除。
     * // by [GLM] CHB admin 不再豁免写操作（仅创建者/历史无主可改删），
     * admin 对他人看板仅保留只读可见与个人首页自助，详见 isEditableBy。
     */
    @Override
    public void assureWriteAccess(Long id, String operatorName) {
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        String owner = entity.getCreateBy();
        if (isEditableBy(owner, operatorName)) {
            return;
        }
        log.warn("【等保2.0】大屏所有权拦截: operator={}, owner={}, panelId={}", operatorName, owner, id);
        throw new BusinessException(FORBIDDEN, "仅驾驶舱创建者可执行该操作");
    }
    /**
     * 更新大屏属性（名称、样式、数据、状态）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, PanelRequest request, String operatorName) {
        log.info("[update] 更新大屏, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        // // by [GLM] CHB 只取元数据：更新字段来自请求，无需把旧 panel_data/snapshot 读回
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (request.getName() != null) {
            String newName = request.getName().trim();
            // 同名唯一校验（排除自身，按创建者隔离；node_type/pid/create_by 以库内现值为准） // by [GLM] ZR
            assertNameUnique(id, newName, entity.getNodeType(), entity.getPid(), entity.getCreateBy());
            entity.setName(newName);
        }
        if (request.getPanelStyle() != null) {
            entity.setPanelStyle(request.getPanelStyle());
        }
        if (request.getPanelData() != null) {
            entity.setPanelData(request.getPanelData());
        }
        if (request.getSnapshot() != null) {
            entity.setSnapshot(request.getSnapshot());
        }
        if (request.getStatus() != null) {
            entity.setStatus(request.getStatus());
        }
        entity.setUpdateBy(operatorName);
        panelGroupMapper.updateById(entity);
        log.info("[update] 大屏更新完成, id={}", id);
    }
    /**
     * 【轻量改名】只更新 name/update_by/update_time：复用动态 updateById（仅设值 name/update_by，
     * 其余列不进 SET），跳过 update 路径的画布大字段读写；名称冲突校验与所有权校验同 update。
     * // by [GLM] ZR（问题16：目录树内联改名不再走全量 update）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void renamePanel(Long id, String name, String operatorName) {
        log.info("[renamePanel] 重命名大屏, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        BiPanelGroup meta = panelGroupMapper.selectMetaById(id);
        if (meta == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        // 同名唯一校验（排除自身，按创建者隔离；node_type/pid/create_by 以库内现值为准）
        String normalizedName = "";
        if (name != null) {
            normalizedName = name;
        }
        assertNameUnique(id, normalizedName, meta.getNodeType(), meta.getPid(), meta.getCreateBy());
        BiPanelGroup upd = new BiPanelGroup();
        upd.setId(id);
        upd.setName(name.trim());
        upd.setUpdateBy(operatorName);
        // updateById 动态 SET：只落 name/update_by + update_time=NOW()
        panelGroupMapper.updateById(upd);
        log.info("[renamePanel] 大屏重命名完成, id={}, name={}", id, name);
    }
    /**
     * 保存已发布看板的图表后同步刷新发布冻结内容：scope 沿用现有发布范围记录
     * （bi_panel_published.publish_scope 优先，回退看板行 publish_scope），
     * 使发布后新增/改动的图表进入冻结内容，查看端不再 403。
     * // by [GLM] ZR（问题31）
     */
    @Override
    public void refreshPublishedContent(Long panelId) {
        if (panelId == null) {
            return;
        }
        BiPanelGroup meta = panelGroupMapper.selectMetaById(panelId);
        if (meta == null || !STATUS_PUBLISHED.equalsIgnoreCase(meta.getStatus())) {
            return;
        }
        BiPanelPublished pp = panelPublishedMapper.selectByPanelId(panelId);
        String scope = Optional.ofNullable(meta.getPublishScope()).orElse(SCOPE_ALL);
        if (pp != null && pp.getPublishScope() != null && !pp.getPublishScope().isBlank()) {
            scope = pp.getPublishScope();
        }
        freezePublishedContent(panelId, scope);
        log.info("[refreshPublishedContent] 发布冻结内容已随图表保存刷新, panelId={}, scope={}", panelId, scope);
    }
    /**
     * 删除大屏及其关联的图表、布局、链接、分享、过滤组件（级联删除）。
     * 文件夹类型需检查是否存在子节点。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String operatorName) {
        log.info("[delete] 删除大屏, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        // 默认驾驶舱守卫：系统内置面板不可删除 // by [GLM] ZR
        if (entity.getIsDefault() != null && entity.getIsDefault() == 1) {
            throw new BusinessException("系统内置驾驶舱不可删除");
        }
        // 文件夹: 检查子节点
        if ("folder".equals(entity.getNodeType())) {
            int childCount = panelGroupMapper.countByPid(id);
            if (childCount > 0) {
                log.error("[delete] 文件夹下存在子节点，无法删除, id={}, childCount={}", id, childCount);
                throw new BusinessException("文件夹下存在子项，无法删除");
            }
        }
        // 级联删除
        chartViewMapper.deleteByPanelId(id);
        panelDesignMapper.deleteByPanelId(id);
        linkMapper.deleteByPanelId(id);
        shareMapper.deleteByPanelId(id);
        filterMapper.deleteByPanelId(id);
        // by [GLM] ZR（级联清理发布授权与首页作用域绑定，避免悬挂引用）
        panelGroupMapper.deletePublishUsersByPanelId(id);
        homeScopeMapper.deleteByPanelId(id);
        panelGroupMapper.deleteById(id);
        log.info("[delete] 大屏删除完成, id={}", id);
    }
    /**
     * 设为默认驾驶舱（系统内置）：清其它标记，要求已发布；来源置为系统设置 // by [GLM] ZR
     * // by [GLM] CHB 等保遗留 #6：改全局默认驾驶舱影响所有人首页，
     * 语义等同 publish，先复用 assureWriteAccess（创建者本人/admin/历史无主大屏）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setDefaultPanel(Long id, String operatorName) {
        log.info("[setDefaultPanel] 设为默认驾驶舱, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        com.aidemo.api.bi.entity.BiPanelGroup panel = panelGroupMapper.selectMetaById(id);
        if (panel == null || !NODE_TYPE_PANEL.equals(panel.getNodeType())) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (!STATUS_PUBLISHED.equalsIgnoreCase(panel.getStatus())) {
            throw new BusinessException("请先发布驾驶舱，再设为系统内置");
        }
        panelGroupMapper.clearDefaultFlag();
        com.aidemo.api.bi.entity.BiPanelGroup upd = new com.aidemo.api.bi.entity.BiPanelGroup();
        upd.setId(id);
        upd.setIsDefault(1);
        upd.setUpdateBy("system");
        panelGroupMapper.updateById(upd);
        log.info("[setDefaultPanel] 默认驾驶舱已设置, id={}, name={}", id, panel.getName());
    }
    /**
     * 取消默认驾驶舱 // by [GLM] ZR
     * // by [GLM] CHB 等保遗留 #6：同 setDefaultPanel，先做所有权校验。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unsetDefaultPanel(Long id, String operatorName) {
        log.info("[unsetDefaultPanel] 取消默认驾驶舱, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        com.aidemo.api.bi.entity.BiPanelGroup panel = panelGroupMapper.selectMetaById(id);
        if (panel == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (panel.getIsDefault() == null || panel.getIsDefault() != 1) {
            return;
        }
        com.aidemo.api.bi.entity.BiPanelGroup upd = new com.aidemo.api.bi.entity.BiPanelGroup();
        upd.setId(id);
        upd.setIsDefault(0);
        panelGroupMapper.updateById(upd);
        log.info("[unsetDefaultPanel] 默认驾驶舱已取消, id={}", id);
    }
    /**
     * 发布大屏并原子更新发布范围及指定用户授权。
     * // by [GLM] CHB P0-4 IDOR：发布/改发布范围等同编辑大屏，
     * 先复用 assureWriteAccess（创建者本人或 admin、历史无主大屏放行），拦截越权改授权名单。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] CHB Sonar S3776：发布范围/目标解析与落库提取为私有方法（校验口径不变）
    /**
    * 处理发布。
     *
    * @param id 参数。
    * @param request 参数。
     */
    public void publish(Long id, PublishRequest request, String operatorName) {
        assureWriteAccess(id, operatorName);
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null || !NODE_TYPE_PANEL.equals(entity.getNodeType())) {
            throw new BusinessException("驾驶舱不存在");
        }
        String scope = resolvePublishScope(request);
        PublishTargets targets = resolvePublishTargets(request, scope);
        panelGroupMapper.deletePublishUsersByPanelId(id);
        panelGroupMapper.deletePublishTargetsByPanelId(id);
        insertPublishTargets(id, scope, targets);
        entity.setPublishScope(scope);
        entity.setStatus(STATUS_PUBLISHED);
        // 草稿/发布分离：发布时冻结当前草稿内容（面板大字段+全部图表配置），查看端读冻结版 // by [GLM] ZR
        freezePublishedContent(id, scope);
        panelGroupMapper.updateById(entity);
        log.info("[publish] 大屏发布完成, id={}, scope={}, userCount={}", id, scope, targets.userIds().size());
    }
    /** 发布目标集合（指定用户/角色/角色组） */
    private record PublishTargets(Set<Long> userIds, Set<Long> roleIds, Set<Long> groupIds) {}
    /** 解析发布范围（缺省 ALL；仅支持 ALL/SELECTED/ROLE/ROLE_GROUP，非法即 400） */
    private static String resolvePublishScope(PublishRequest request) {
        String scope = SCOPE_ALL;
        if (request != null && request.getScope() != null && !request.getScope().isBlank()) {
            scope = request.getScope().trim().toUpperCase(Locale.ROOT);
        }
        boolean knownScope = SCOPE_ALL.equals(scope) || SCOPE_SELECTED.equals(scope)
                || SCOPE_ROLE.equals(scope) || SCOPE_ROLE_GROUP.equals(scope);
        if (!knownScope) {
            throw new BusinessException(BAD_REQUEST, "发布范围仅支持 ALL/SELECTED/ROLE/ROLE_GROUP");
        }
        return scope;
    }
    /** 解析并校验发布目标（ID 有效性 + 各作用域最小目标数） */
    private PublishTargets resolvePublishTargets(PublishRequest request, String scope) {
        List<Long> requestedUserIds = null;
        if (request != null) {
            requestedUserIds = request.getTargetUserIds();
        }
        Set<Long> userIds = resolveTargetIds(requestedUserIds, "指定用户ID无效");
        if (SCOPE_SELECTED.equals(scope) && userIds.isEmpty()) {
            throw new BusinessException(BAD_REQUEST, "指定用户发布时至少选择一位用户");
        }
        // 角色/角色组发布目标（ by [GLM] ZR）
        List<Long> requestedRoleIds = null;
        if (request != null) {
            requestedRoleIds = request.getTargetRoleIds();
        }
        Set<Long> roleIds = resolveTargetIds(requestedRoleIds, "发布目标ID无效");
        List<Long> requestedGroupIds = null;
        if (request != null) {
            requestedGroupIds = request.getTargetRoleGroupIds();
        }
        Set<Long> groupIds = resolveTargetIds(requestedGroupIds, "发布目标ID无效");
        if (SCOPE_ROLE.equals(scope) && roleIds.isEmpty()) {
            throw new BusinessException(BAD_REQUEST, "指定角色发布时至少选择一个角色");
        }
        if (SCOPE_ROLE_GROUP.equals(scope) && groupIds.isEmpty()) {
            throw new BusinessException(BAD_REQUEST, "指定角色组发布时至少选择一个角色组");
        }
        return new PublishTargets(userIds, roleIds, groupIds);
    }
    /** 发布目标 ID 列表去重 + 有效性校验（null 视为空；含非正整数即 400） */
    private static Set<Long> resolveTargetIds(List<Long> requestedIds, String invalidMessage) {
        if (requestedIds == null) {
            return new LinkedHashSet<>();
        }
        Set<Long> ids = new LinkedHashSet<>(requestedIds);
        if (ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException(BAD_REQUEST, invalidMessage);
        }
        return ids;
    }
    /** 删除旧目标后按作用域写新目标（SEC-024：逐条 insert 合并为 foreach 批量插入） */
    private void insertPublishTargets(Long id, String scope, PublishTargets targets) {
        if (SCOPE_SELECTED.equals(scope) && !targets.userIds().isEmpty()) {
            panelGroupMapper.insertPublishUsers(id, new ArrayList<>(targets.userIds()));
            return;
        }
        if (SCOPE_ROLE.equals(scope)) {
            insertTargetRows(id, SCOPE_ROLE, targets.roleIds());
        }
        if (SCOPE_ROLE_GROUP.equals(scope)) {
            insertTargetRows(id, SCOPE_ROLE_GROUP, targets.groupIds());
        }
    }

    /** 按目标类型批量插入角色/角色组发布目标（SEC-024 foreach）。 */
    private void insertTargetRows(Long id, String targetType, Set<Long> targetIds) {
        if (targetIds.isEmpty()) {
            return;
        }
        List<PublishTargetRow> rows = targetIds.stream()
                .map(targetId -> new PublishTargetRow(IdUtil.nextId(), targetType, targetId))
                .collect(Collectors.toList());
        panelGroupMapper.insertPublishTargets(id, rows);
    }
    // ═══ 草稿/发布分离（ by [GLM] ZR）═══

    /** 发布时冻结当前草稿内容（面板大字段 + 全部图表配置）到 bi_panel_published */
    private void freezePublishedContent(Long panelId, String scope) {
        BiPanelGroup full = panelGroupMapper.selectById(panelId);
        List<BiChartView> charts = chartViewMapper.selectByPanelId(panelId);
        com.fasterxml.jackson.databind.node.ObjectNode content = PUBLISHED_CONTENT_MAPPER.createObjectNode();
        // 类型局部引用（Sonar S1942/S2211 收口）
        String panelDataValue = "[]";
        if (full.getPanelData() != null) {
            panelDataValue = full.getPanelData();
        }
        content.put(KEY_PANEL_DATA, panelDataValue);
        String panelStyleValue = "{}";
        if (full.getPanelStyle() != null) {
            panelStyleValue = full.getPanelStyle();
        }
        content.put(KEY_PANEL_STYLE, panelStyleValue);
        if (full.getSnapshot() != null) {
            content.put(KEY_SNAPSHOT, full.getSnapshot());
        }
        content.set(KEY_CHARTS, PUBLISHED_CONTENT_MAPPER.valueToTree(charts));
        BiPanelPublished pp = new BiPanelPublished();
        pp.setPanelId(panelId);
        try {
            pp.setContent(PUBLISHED_CONTENT_MAPPER.writeValueAsString(content));
        } catch (JsonProcessingException e) {
            // SEC-025：内部序列化异常细节不下发给前端，固定文案 + 服务端日志定位 // by [GLM] CHB
            log.warn("[publish] 发布内容序列化失败, panelId={}", panelId, e);
            throw new BusinessException("发布内容处理失败，请稍后重试");
        }
        pp.setPublishScope(scope);
        panelPublishedMapper.insertOrUpdate(pp);
    }
    @Override
    public List<BiChartView> applyPublishedContent(BiPanelGroup entity) {
        if (!isPublishedEntity(entity)) {
            return null;
        }
        BiPanelPublished pp = panelPublishedMapper.selectByPanelId(entity.getId());
        if (pp == null) {
            // 历史发布（无冻结内容）：保持旧行为（读实时行），本次重新发布后生效
            return null;
        }
        return parseFrozenContent(pp, entity);
    }

    /** 解析冻结内容并回填实体大字段，失败返回 null 回退实时行。 */
    private static List<BiChartView> parseFrozenContent(BiPanelPublished pp, BiPanelGroup entity) {
        try {
            JsonNode contentNode = PUBLISHED_CONTENT_MAPPER.readTree(pp.getContent());
            if (contentNode.hasNonNull(KEY_PANEL_DATA)) {
                entity.setPanelData(contentNode.get(KEY_PANEL_DATA).asText());
            }
            if (contentNode.hasNonNull(KEY_PANEL_STYLE)) {
                entity.setPanelStyle(contentNode.get(KEY_PANEL_STYLE).asText());
            }
            if (contentNode.hasNonNull(KEY_SNAPSHOT) && !contentNode.get(KEY_SNAPSHOT).isNull()) {
                entity.setSnapshot(contentNode.get(KEY_SNAPSHOT).asText());
            }
            JsonNode chartsNode = contentNode.get(KEY_CHARTS);
            if (chartsNode != null && chartsNode.isArray()) {
                BiChartView[] arr = PUBLISHED_CONTENT_MAPPER.treeToValue(chartsNode, BiChartView[].class);
                return new ArrayList<>(List.of(arr));
            }
            return null;
        } catch (Exception e) {
            log.warn("[applyPublishedContent] 冻结内容解析失败, panelId={}, 回退实时行: {}", entity.getId(), e.getMessage());
            return null;
        }
    }
    /** 发布态实体判定（含空值与状态一致性）。 */
    private static boolean isPublishedEntity(BiPanelGroup entity) {
        return entity != null && STATUS_PUBLISHED.equals(entity.getStatus());
    }

    @Override
    public com.aidemo.api.bi.vo.ChartVO getPublishedChartVO(Long panelId, Long chartId) {
        BiPanelPublished pp = panelPublishedMapper.selectByPanelId(panelId);
        if (pp != null) {
            return loadPublishedChartOrFallback(pp, panelId, chartId);
        }
        return loadLiveChartVO(panelId, chartId);
    }
    /**
     * 冻结内容优先取图：命中即返回；"冻结内容确认不存在"直接返回 null 不回退（发布后新增草稿图表不对外可见）；
     * 仅解析异常降级实时行。
     */
    private ChartVO loadPublishedChartOrFallback(BiPanelPublished pp, Long panelId, Long chartId) {
        try {
            return StreamSupport.stream(
                    PUBLISHED_CONTENT_MAPPER.readTree(pp.getContent()).path(KEY_CHARTS).spliterator(), false)
                    .filter(chartNode -> chartNode.path("id").asLong() == chartId)
                    .findFirst()
                    .map(chartNode -> toFrozenChartVO(chartNode, panelId, chartId))
                    .filter(java.util.Objects::nonNull)
                    .orElse(null);
        } catch (Exception e) {
            log.warn("[getPublishedChartVO] 冻结图表解析失败, panelId={}, chartId={}, 回退实时行", panelId, chartId, e);
        }
        return loadLiveChartVO(panelId, chartId);
    }
    /** 冻结图表节点反序列化并转 VO（供流查找复用）。 */
    private static ChartVO toFrozenChartVO(JsonNode chartNode, Long panelId, Long chartId) {
        try {
            BiChartView entity = PUBLISHED_CONTENT_MAPPER.treeToValue(chartNode, BiChartView.class);
            return ChartVO.fromEntity(entity);
        } catch (Exception e) {
            log.warn("[getPublishedChartVO] 冻结图表节点转换失败, panelId={}, chartId={}, 回退实时行", panelId, chartId, e);
            return null;
        }
    }
    /** 实时行回退（历史发布无冻结内容兼容）+ 归属校验（P0-4 IDOR 收口）。 */
    private ChartVO loadLiveChartVO(Long panelId, Long chartId) {
        BiChartView live = chartViewMapper.selectById(chartId);
        if (live == null || live.getPanelId() == null || !live.getPanelId().equals(panelId)) {
            Long livePanelId = null;
            if (live != null) {
                livePanelId = live.getPanelId();
            }
            log.warn("[getPublishedChartVO] 回退实时图表归属不匹配, panelId={}, chartId={}, livePanelId={}",
                    panelId, chartId, livePanelId);
            return null;
        }
        return ChartVO.fromEntity(live);
    }
    /**
     * 设为系统首页驾驶舱（清除原首页标记，要求大屏已发布）。
     * // by [GLM] CHB 等保遗留 #6：全局首页影响所有用户，
     * 语义等同 publish（scope=ALL 全局设置），先复用 assureWriteAccess（创建者本人/admin），
     * 不另造 admin-only 判定。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] ZR
    /**
    * 对首页大屏 执行设置 操作。
     *
    * @param id 参数。
     */
    public void setHomePanel(Long id, String operatorName) {
        log.info("[setHomePanel] 设为首页, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null || !NODE_TYPE_PANEL.equals(entity.getNodeType())) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (!STATUS_PUBLISHED.equalsIgnoreCase(entity.getStatus())) {
            throw new BusinessException(BAD_REQUEST, "请先发布驾驶舱，再设为首页");
        }
        panelGroupMapper.clearHomeFlag();
        entity.setIsHome(1);
        panelGroupMapper.updateById(entity);
        log.info("[setHomePanel] 首页设置完成, id={}, name={}", id, entity.getName());
    }
    @Override
    // by [GLM] ZR（三级解析：个人 > 角色组 > 全局；任一级无权查看则继续降级）
    // by [GLM] CHB 回传 homeSource（USER/ROLE_GROUP/ROLE/GLOBAL/DEFAULT）与 personalHomeId：
    // 个人绑定解除后会降级命中全局/角色组首页，若仍按"实际首页"判定，前端会把继承首页误显示为「取消我的首页」且点击无效
    /**
    * 对首页大屏For用户 执行获取 操作。
     *
    * @return 结果。
     */
    public PanelVO getHomePanelForUser(Long userId) {
        requireAuthenticatedUser(userId);
        // 个人绑定（即使本人当前无权查看该大屏也回传，供前端准确显示"我的首页"状态）
        BiPanelHomeScope personal = homeScopeMapper.selectByScope(SCOPE_USER, userId);
        Long personalPanelId = null;
        if (personal != null) {
            personalPanelId = personal.getPanelId();
        }
        // 1. 个人专属首页（命中即标注来源与个人绑定 ID）
        PanelVO vo = tryHomePanel(personalPanelId, userId, "个人");
        if (vo != null) {
            return annotateHomeSource(vo, HOME_SOURCE_USER, personalPanelId);
        }
        // 2. 角色组专属首页（多组按绑定更新时间倒序，命中第一个有权看的）
        if (vo == null) {
            List<Long> userGroupIds = homeScopeMapper.selectUserGroupIds(userId);
            vo = tryScopeHome(userGroupIds, userId, personalPanelId,
                    "角色组", HOME_SOURCE_ROLE_GROUP, homeScopeMapper::selectRoleGroupBindings);
        }
        // 3. 角色级首页（所属启用角色，多角色按绑定更新时间倒序） // by [GLM] ZR
        if (vo == null) {
            List<Long> userRoleIds = homeScopeMapper.selectUserRoleIds(userId);
            vo = tryScopeHome(userRoleIds, userId, personalPanelId,
                    "角色", HOME_SOURCE_ROLE, homeScopeMapper::selectRoleBindings);
        }
        // 4. 全局首页（is_home）
        if (vo == null) {
            vo = tryGlobalHome(userId, personalPanelId);
        }
        // 5. 默认驾驶舱兜底（系统内置，已发布；仍过权限校验）// by [GLM] ZR
        if (vo == null) {
            vo = tryDefaultHome(userId, personalPanelId);
        }
        if (vo != null) {
            return vo;
        }
        log.debug("[getHomePanelForUser] 三级首页均未命中, 回退默认首页, userId={}", userId);
        return null;
    }
    /** 全局首页（is_home）尝试：命中即标注来源返回（S1142：自 getHomePanelForUser 提取）。 */
    private PanelVO tryGlobalHome(Long userId, Long personalPanelId) {
        BiPanelGroup home = panelGroupMapper.selectHomePanel();
        Long globalHomeId = null;
        if (home != null) {
            globalHomeId = home.getId();
        }
        PanelVO vo = tryHomePanel(globalHomeId, userId, "全局");
        if (vo != null) {
            return annotateHomeSource(vo, HOME_SOURCE_GLOBAL, personalPanelId);
        }
        return null;
    }
    /** 默认驾驶舱兜底尝试（系统内置，已发布；仍过权限校验，S1142：自 getHomePanelForUser 提取）。 */
    private PanelVO tryDefaultHome(Long userId, Long personalPanelId) {
        com.aidemo.api.bi.entity.BiPanelGroup defPanel = panelGroupMapper.selectDefaultPanel();
        if (defPanel == null) {
            return null;
        }
        PanelVO vo = tryHomePanel(defPanel.getId(), userId, "默认驾驶舱");
        if (vo != null) {
            return annotateHomeSource(vo, HOME_SOURCE_DEFAULT, personalPanelId);
        }
        return null;
    }
    /**
     * 按绑定列表降级尝试首页（命中第一个有权看的即返回并标注来源）。
     * // by [GLM] CHB Sonar S3776：角色组/角色两段循环的共用提取（降级顺序不变）。
     */
    private PanelVO tryScopeHome(List<Long> scopeIds, Long userId, Long personalPanelId,
                                 String sourcePrefix, String homeSource,
                                 Function<List<Long>, List<BiPanelHomeScope>> bindingsLoader) {
        if (scopeIds == null || scopeIds.isEmpty()) {
            return null;
        }
        // by [Codex] Sonar S9391：存在性循环收敛为流查找，命中首个有权查看的绑定
        return bindingsLoader.apply(scopeIds).stream()
                .map(binding -> tryHomePanel(binding.getPanelId(), userId, sourcePrefix + binding.getScopeId()))
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .map(vo -> annotateHomeSource(vo, homeSource, personalPanelId))
                .orElse(null);
    }
    /**
     * 标注生效首页来源与个人绑定，供前端区分"我的首页"和继承来的首页。
     * // by [GLM] CHB
     */
    private static PanelVO annotateHomeSource(PanelVO vo, String homeSource, Long personalHomeId) {
        vo.setHomeSource(homeSource);
        vo.setPersonalHomeId(personalHomeId);
        return vo;
    }
    /** 查询大屏发布范围与授权名单 // by [GLM] ZR */
    @Override
    public Map<String, Object> getPublishInfo(Long panelId) {
        BiPanelGroup panel = panelGroupMapper.selectMetaById(panelId);
        if (panel == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        return collectPublishInfo(panel);
    }

    /** 组装发布范围与授权名单视图（published 才回填名单）。 */
    private Map<String, Object> collectPublishInfo(BiPanelGroup panel) {
        Map<String, Object> info = new LinkedHashMap<>();
        boolean published = STATUS_PUBLISHED.equalsIgnoreCase(panel.getStatus());
        info.put("status", panel.getStatus());
        String publishScope = null;
        if (published) {
            publishScope = Optional.ofNullable(panel.getPublishScope()).orElse(SCOPE_ALL);
        }
        info.put("publishScope", publishScope);
        boolean includeUsers = published && SCOPE_SELECTED.equals(panel.getPublishScope());
        List<Map<String, Object>> users = loadPublishNames(includeUsers,
                () -> panelGroupMapper.selectPublishUserNames(panel.getId()));
        boolean includeRoles = published && SCOPE_ROLE.equals(panel.getPublishScope());
        List<Map<String, Object>> roles = loadPublishNames(includeRoles,
                () -> panelGroupMapper.selectPublishTargetNames(panel.getId(), SCOPE_ROLE));
        boolean includeRoleGroups = published && SCOPE_ROLE_GROUP.equals(panel.getPublishScope());
        List<Map<String, Object>> roleGroups = loadPublishNames(includeRoleGroups,
                () -> panelGroupMapper.selectPublishTargetNames(panel.getId(), SCOPE_ROLE_GROUP));
        info.put("users", users);
        info.put("roles", roles);
        info.put("roleGroups", roleGroups);
        return info;
    }

    /** 条件加载发布名单，不满足条件返回空列表。 */
    private List<Map<String, Object>> loadPublishNames(boolean required,
            Supplier<List<Map<String, Object>>> loader) {
        if (!required) {
            return new ArrayList<>();
        }
        return loader.get();
    }
    /**
     * 解析首页作用域 ID 并执行归属校验：
     * USER 默认绑本人（代设他人须过大屏归属校验）；ROLE/ROLE_GROUP 必须显式指定且影响一群用户 → 归属校验。
     * // by [GLM] CHB Sonar S3776：自 setHomeScope 提取，校验口径不变。
     */
    private Long resolveHomeScopeId(Long panelId, HomeScopeRequest request, String scopeType,
                                    Long operatorUserId, String operatorName) {
        Long scopeId;
        if (SCOPE_USER.equals(scopeType)) {
            // USER 作用域默认绑当前登录用户；用户管理创建用户时可代指定 targetUserId // by [GLM] ZR
            scopeId = operatorUserId;
            if (request.getTargetUserId() != null && request.getTargetUserId() > 0) {
                scopeId = request.getTargetUserId();
            }
            // by [GLM] CHB 代设他人个人首页等同改他人配置 → 大屏归属校验；
            // 绑本人（自助场景）放行，保持普通用户设置个人驾驶舱能力。
            if (!Objects.equals(scopeId, operatorUserId)) {
                assureWriteAccess(panelId, operatorName);
            }
            return scopeId;
        }
        // 角色级首页必须指定角色 // by [GLM] ZR
        if (request.getScopeId() == null || request.getScopeId() <= 0) {
            String message = "角色组首页必须指定角色组";
            if (SCOPE_ROLE.equals(scopeType)) {
                message = "角色首页必须指定角色";
            }
            throw new BusinessException(BAD_REQUEST, message);
        }
        scopeId = request.getScopeId();
        // by [GLM] CHB 角色/角色组首页影响一群用户的首页 → 大屏归属校验（等同 publish）
        assureWriteAccess(panelId, operatorName);
        return scopeId;
    }
    /**
     * 尝试按授权加载首页大屏，无权或不存在返回 null 继续降级。
     */
    // by [GLM] ZR
    private PanelVO tryHomePanel(Long panelId, Long userId, String source) {
        if (panelId == null) {
            return null;
        }
        try {
            PanelVO vo = getPublishedForUser(panelId, userId);
            log.debug("[tryHomePanel] 命中{}首页驾驶舱, panelId={}, userId={}", source, panelId, userId);
            return vo;
        } catch (BusinessException e) {
            log.debug("[tryHomePanel] 当前用户无权查看{}首页驾驶舱, 继续降级, panelId={}, userId={}", source, panelId, userId);
            return null;
        }
    }
    /**
     * 按作用域设置首页驾驶舱。
     * GLOBAL 复用 is_home；ROLE_GROUP/USER 写绑定表（同作用域仅一个面板，重复设置即覆盖）。
     * // by [GLM] CHB 等保遗留 #6：改全局/角色组/角色/他人个人首页
     * 影响他人首页，语义等同 publish，先复用 assureWriteAccess（创建者本人/admin/历史无主大屏）；
     * 仅 USER 作用域绑定本人时免大屏归属校验（个人偏好自助设置，绑定记录归本人所有）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] ZR
    // by [GLM] CHB COD-AUTH：绑定 create_by 原经 String.valueOf(operatorUserId)，
    // userId 缺失时会落字面量 "null"——现入口先强制登录身份（401），杜绝 "null" 字符串入库。
    /**
    * 对首页作用域 执行设置 操作。
     *
    * @param panelId 参数。
    * @param request 参数。
    * @param operatorUserId 参数。
     */
    public void setHomeScope(Long panelId, HomeScopeRequest request, Long operatorUserId, String operatorName) {
        requireAuthenticatedUser(operatorUserId);
        String scopeType = "";
        if (request.getScopeType() != null) {
            scopeType = request.getScopeType().trim().toUpperCase(Locale.ROOT);
        }
        boolean knownScope = SCOPE_GLOBAL.equals(scopeType) || SCOPE_ROLE_GROUP.equals(scopeType)
                || SCOPE_ROLE.equals(scopeType) || SCOPE_USER.equals(scopeType);
        if (!knownScope) {
            throw new BusinessException(BAD_REQUEST, "作用域类型仅支持 GLOBAL / ROLE_GROUP / ROLE / USER");
        }
        if (SCOPE_GLOBAL.equals(scopeType)) {
            setHomePanel(panelId, operatorName);
            return;
        }
        BiPanelGroup entity = panelGroupMapper.selectMetaById(panelId);
        if (entity == null || !NODE_TYPE_PANEL.equals(entity.getNodeType())) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (!STATUS_PUBLISHED.equalsIgnoreCase(entity.getStatus())) {
            throw new BusinessException(BAD_REQUEST, "请先发布驾驶舱，再设为首页");
        }
        // by [GLM] CHB Sonar S3776：作用域 ID 解析与归属校验提取为 resolveHomeScopeId（校验口径不变）
        Long scopeId = resolveHomeScopeId(panelId, request, scopeType, operatorUserId, operatorName);
        String operator = String.valueOf(operatorUserId);
        BiPanelHomeScope scope = new BiPanelHomeScope();
        scope.setId(IdUtil.nextId());
        scope.setScopeType(scopeType);
        scope.setScopeId(scopeId);
        scope.setPanelId(panelId);
        scope.setCreateBy(operator);
        scope.setUpdateBy(operator);
        homeScopeMapper.upsert(scope);
        log.info("[setHomeScope] 首页作用域设置完成, panelId={}, scopeType={}, scopeId={}, operator={}",
                panelId, scopeType, scopeId, operator);
    }
    /**
     * 查询全部首页作用域绑定（管理页展示）。
     * // by [GLM] CHB COD-AUTH 读路径按大屏创建者隔离：
     * 前端仅角色组管理配置页（RoleGroupList.vue）调用该端点（首页渲染走 /panel/home 三级解析，不依赖此列表），
     * 故对绑定的大屏逐条做 isEditableBy 归属过滤——操作人只能看到/管理自己创建的大屏的绑定，
     * 与 setHomeScope/deleteHomeScope 的 assureWriteAccess 写口径一致（他人面板的绑定本就不可管理，
     * 现在读也不回传，fail-closed）。
     */
    @Override
    public List<HomeScopeVO> listHomeScopes(String operatorName) {
        requireOperatorName(operatorName);
        List<BiPanelHomeScope> scopes = homeScopeMapper.selectAll();
        if (scopes.isEmpty()) {
            return List.of();
        }
        // // by [GLM] CHB 批量取名称，消除循环 selectById（N+1，且原查询整行含大字段）
        List<Long> panelIds = scopes.stream()
                .map(BiPanelHomeScope::getPanelId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, BiPanelGroup> panelMetas;
        if (panelIds.isEmpty()) {
            panelMetas = Map.of();
        } else {
            panelMetas = panelGroupMapper.selectNamesByIds(panelIds).stream()
                    .collect(Collectors.toMap(BiPanelGroup::getId, p -> p, (a, b) -> a));
        }
        return scopes.stream()
                .filter(entity -> {
                    BiPanelGroup panel = panelMetas.get(entity.getPanelId());
                    // 绑定大屏已删除或非本人创建 → 不回传（fail-closed）
                    return panel != null && isEditableBy(panel.getCreateBy(), operatorName);
                })
                .map(entity -> HomeScopeVO.fromEntity(entity,
                        panelMetas.get(entity.getPanelId()).getName()))
                .toList();
    }
    @Override
    // by [GLM] ZR
    // by [GLM] CHB 等保遗留 #6：解除 ROLE_GROUP 绑定影响一群用户的首页，
    // 先反查绑定记录所属大屏并复用 assureWriteAccess（创建者本人/admin）；USER 作用域保留
    // "仅本人解除自身绑定"（绑定记录归本人所有，属个人偏好自助，不做大屏归属校验）。
    /**
    * 对首页作用域 执行删除 操作。
     *
    * @param scopeType 参数。
    * @param scopeId 参数。
    * @param operatorUserId 参数。
     */
    public void deleteHomeScope(String scopeType, Long scopeId, Long operatorUserId, String operatorName) {
        String type = "";
        if (scopeType != null) {
            type = scopeType.trim().toUpperCase(Locale.ROOT);
        }
        if (!SCOPE_ROLE_GROUP.equals(type) && !"USER".equals(type)) {
            throw new BusinessException(BAD_REQUEST, "作用域类型仅支持 ROLE_GROUP / USER");
        }
        if ("USER".equals(type) && !scopeId.equals(operatorUserId)) {
            // 个人首页仅允许本人解除
            throw new BusinessException(FORBIDDEN, "仅可解除本人的个性化首页");
        }
        if (SCOPE_ROLE_GROUP.equals(type)) {
            BiPanelHomeScope binding = homeScopeMapper.selectByScope(type, scopeId);
            if (binding != null && binding.getPanelId() != null) {
                assureWriteAccess(binding.getPanelId(), operatorName);
            }
        }
        homeScopeMapper.deleteByScope(type, scopeId);
        log.info("[deleteHomeScope] 首页作用域绑定已解除, scopeType={}, scopeId={}, operator={}", type, scopeId, operatorName);
    }
    /**
     * 取消发布大屏，将状态置为 draft。
     * // by [GLM] CHB P0-4 IDOR：取消发布等同编辑大屏，先做所有权校验。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unpublish(Long id, String operatorName) {
        log.info("[unpublish] 取消发布大屏, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        BiPanelGroup entity = panelGroupMapper.selectMetaById(id);
        if (entity == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        panelGroupMapper.deletePublishUsersByPanelId(id);
        entity.setStatus("draft");
        entity.setPublishScope("ALL");
        panelGroupMapper.updateById(entity);
        log.info("[unpublish] 取消发布完成, id={}", id);
    }
    /**
     * 引用指定数据集的大屏清单（图表绑定 / 过滤组件 / 画布组件三条通道）。
     * 查询全部在本库完成，供 data-warehouse 走服务调用，避免跨库直连。
     */
    // by CHB
    @Override
    public List<Map<String, Object>> listRefPanelsByDataset(Long datasetId) {
        if (datasetId == null || datasetId <= 0) {
            throw new BusinessException("数据集ID无效");
        }
        return panelGroupMapper.selectRefPanelsByDataset(datasetId);
    }
    // ── 树构建 ──────────────────────────────────────
    private List<PanelVO> buildTree(List<BiPanelGroup> all, Long pid) {
        Map<Long, List<BiPanelGroup>> grouped = all.stream()
                .collect(Collectors.groupingBy(BiPanelGroup::getPid));
        return buildChildren(grouped, pid);
    }
    private static List<PanelVO> buildChildren(Map<Long, List<BiPanelGroup>> grouped, Long pid) {
        List<BiPanelGroup> children = grouped.getOrDefault(pid, new ArrayList<>());
        return children.stream().map(child -> {
            PanelVO vo = PanelVO.fromEntity(child);
            // 目录树只提供卡片元数据和快照，不暴露完整画布配置。
            vo.setPanelStyle(null);
            vo.setPanelData(null);
            vo.setChildren(buildChildren(grouped, child.getId()));
            return vo;
        }).collect(Collectors.toList());
    }
}
