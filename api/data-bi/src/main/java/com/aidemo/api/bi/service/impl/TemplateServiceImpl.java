// by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
// save 的 create_by 只取网关操作人（缺失 401，不再回退请求体）；归属比较统一 trim + 非空白
package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelTemplate;
import com.aidemo.api.bi.entity.BiTemplateUsage;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelTemplateMapper;
import com.aidemo.api.bi.mapper.BiTemplateUsageMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.service.TemplateService;
import com.aidemo.api.bi.util.PanelTemplateZipUtil;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.TemplateRequest;
import com.aidemo.api.bi.vo.TemplateUsageVO;
import com.aidemo.api.bi.vo.TemplateVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import com.aidemo.common.util.TimeZones;
/**
 * 大屏模板服务：模板 CRUD、zip 导入导出、使用模板新建大屏（含图表重建与图表 ID 重写）、使用记录。
 * // by [GLM] CHB 等保遗留 #6：模板保存（更新分支改写他人模板、
 * 新增分支复制他人大屏画布）补归属校验，与模板删除同口径（创建者本人/admin/历史无主）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TemplateServiceImpl implements TemplateService {
    private final BiPanelTemplateMapper templateMapper;
    private final BiPanelGroupMapper panelGroupMapper;
    private final BiTemplateUsageMapper templateUsageMapper;
    private final BiChartViewMapper chartViewMapper;
    private final ObjectMapper objectMapper;
    /** 复用 PanelServiceImpl#assureWriteAccess 的统一所有权判定（创建者本人/admin/历史无主大屏） // by [GLM] CHB */
    private final PanelService panelService;
    /** 模板重建图表的数据集存在性探测（问题44 降级标记 unbound 用） // by [GLM] ZR */
    private final com.aidemo.api.bi.client.DataWarehouseClient dataWarehouseClient;
    /** 模板市场分类白名单：与前端页签 ops/overview/monitor 一一对应 // by [GLM] CHB */
    private static final Set<String> ALLOWED_CATEGORIES = Set.of("ops", "overview", "monitor");
    // by [GLM] CHB Sonar S109：HTTP 状态码与 zip 后缀长度字面量提取常量
    private static final int HTTP_BAD_REQUEST = 400;
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final int HTTP_FORBIDDEN = 403;
    /** ".zip" 后缀字符数，用于去除模板导入文件名的扩展名 */
    private static final int ZIP_SUFFIX_LENGTH = 4;

    @Override
    public List<TemplateVO> list() {
        log.info("[list] 查询模板列表");
        List<TemplateVO> list = templateMapper.selectAll().stream()
                .map(TemplateVO::fromEntity)
                .toList();
        log.debug("[list] 查询完成, 模板数={}", list.size());
        return list;
    }
    @Override
    public TemplateVO getById(Long id) {
        log.info("[getById] 查询模板详情, id={}", id);
        BiPanelTemplate entity = templateMapper.selectById(id);
        if (entity == null) {
            log.error("[getById] 模板不存在, id={}", id);
            throw new BusinessException("模板不存在");
        }
        return TemplateVO.fromEntity(entity);
    }
    /**
     * 保存模板（新增或更新）。
     * // by [GLM] CHB 等保遗留 #6：原实现任意有模块权限的用户可
     * 覆写他人模板（更新分支）或把他人大屏画布复制成自己的模板（sourcePanelId 分支）；
     * 现更新分支复用 delete 同款归属校验（仅创建者本人/admin/历史无主可改），新增分支
     * 从 sourcePanelId 复制前先 assureWriteAccess（同 export-template 口径）；createBy
     * 以网关注入操作人为准，请求体值仅兜底（防客户端伪造归属）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public TemplateVO save(TemplateRequest request, String operatorName) {
        log.info("[save] 保存模板, name={}, id={}, operator={}", request.getName(), request.getId(), operatorName);
        // by [GLM] CHB Sonar S3776：更新/新建分支提取为私有方法（归属校验口径不变）
        BiPanelTemplate entity;
        if (request.getId() != null) {
            entity = updateTemplate(request, operatorName);
        } else {
            entity = createTemplate(request, operatorName);
        }
        log.info("[save] 模板保存完成, id={}", entity.getId());
        return TemplateVO.fromEntity(entity);
    }
    /**
     * 更新分支：不做名称必填校验，允许仅更新快照等部分字段；更新前做归属校验。
     */
    private BiPanelTemplate updateTemplate(TemplateRequest request, String operatorName) {
        BiPanelTemplate entity = templateMapper.selectById(request.getId());
        if (entity == null) {
            throw new BusinessException("模板不存在");
        }
        assureTemplateWriteAccess(entity, operatorName);
        if (request.getName() != null) {
            entity.setName(request.getName());
        }
        if (request.getPanelStyle() != null) {
            entity.setPanelStyle(request.getPanelStyle());
        }
        if (request.getPanelData() != null) {
            entity.setPanelData(request.getPanelData());
        }
        if (request.getCharts() != null) {
            entity.setCharts(request.getCharts());
        }
        if (request.getSnapshot() != null) {
            entity.setSnapshot(request.getSnapshot());
        }
        if (request.getCategory() != null) {
            entity.setCategory(normalizeCategory(request.getCategory()));
        }
        templateMapper.updateById(entity);
        log.info("[save] 更新模板: id={}, name={}", entity.getId(), entity.getName());
        return entity;
    }
    /**
     * 新建分支：名称必填；sourcePanelId 复制源大屏内容（先所有权校验）；create_by 只取网关注入操作人。
     */
    private BiPanelTemplate createTemplate(TemplateRequest request, String operatorName) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessException("模板名称不能为空");
        }
        BiPanelTemplate entity = new BiPanelTemplate();
        entity.setId(IdUtil.nextId());
        entity.setName(request.getName());
        if (request.getTemplateType() != null) {
            entity.setTemplateType(request.getTemplateType());
        } else {
            entity.setTemplateType("self");
        }
        entity.setCategory(normalizeCategory(request.getCategory()));
        if (request.getSourcePanelId() != null) {
            copyFromSourcePanel(entity, request.getSourcePanelId(), operatorName);
        } else {
            entity.setPanelStyle(request.getPanelStyle());
            entity.setPanelData(request.getPanelData());
            entity.setCharts(request.getCharts());
        }
        entity.setSnapshot(request.getSnapshot());
        // by [GLM] CHB COD-AUTH：create_by 只取网关注入操作人（缺失 401），
        // 原实现回退 request.getCreateBy()，客户端可伪造归属成他人模板
        entity.setCreateBy(requireOperatorName(operatorName));
        templateMapper.insert(entity);
        log.info("[save] 创建模板: id={}, name={}", entity.getId(), entity.getName());
        return entity;
    }
    /**
     * 从源大屏复制样式、布局与图表配置（等同导出大屏内容 → 先做所有权校验）// by [GLM] CHB
     */
    private void copyFromSourcePanel(BiPanelTemplate entity, Long sourcePanelId, String operatorName) {
        panelService.assureWriteAccess(sourcePanelId, operatorName);
        BiPanelGroup panel = panelGroupMapper.selectById(sourcePanelId);
        if (panel == null) {
            throw new BusinessException("源驾驶舱不存在");
        }
        entity.setPanelStyle(panel.getPanelStyle());
        entity.setPanelData(panel.getPanelData());
        List<BiChartView> sourceCharts = chartViewMapper.selectByPanelId(sourcePanelId);
        try {
            entity.setCharts(objectMapper.writeValueAsString(sourceCharts));
        } catch (IOException e) {
            // SEC-025：内部序列化异常细节不下发给前端，固定文案 + 服务端日志定位 // by [GLM] CHB
            log.warn("[save] 模板图表数据序列化失败, sourcePanelId={}", sourcePanelId, e);
            throw new BusinessException("模板图表数据处理失败，请稍后重试");
        }
    }
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] ZR
    // by [GLM] CHB 导入支持指定分类（校验后落库，空=未分类）
    /**
    * 对从打包 执行导入 操作。
     *
    * @param file 参数。
    * @param createBy 参数。
    * @return 结果。
     */
    public TemplateVO importFromZip(MultipartFile file, String createBy, String category) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "请选择要导入的模板压缩包");
        }
        // Sonar S2259：file 判空后再取元数据，防止空 multipart 入口 NPE
        log.info("[importFromZip] 导入模板, fileName={}, size={}", file.getOriginalFilename(), file.getSize());
        PanelTemplateZipUtil.TemplatePackage pkg;
        try {
            pkg = PanelTemplateZipUtil.parse(file.getInputStream(), objectMapper);
        } catch (IOException e) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板压缩包读取失败，请确认文件为有效的 zip 格式");
        }
        String fallbackName = file.getOriginalFilename();
        if (fallbackName != null && fallbackName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            fallbackName = fallbackName.substring(0, fallbackName.length() - ZIP_SUFFIX_LENGTH);
        }
        String name;
        if (pkg.name() == null || pkg.name().isBlank()) {
            name = fallbackName;
        } else {
            name = pkg.name();
        }
        if (name == null || name.isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板名称为空，无法导入");
        }
        BiPanelTemplate entity = new BiPanelTemplate();
        entity.setId(IdUtil.nextId());
        entity.setName(name);
        entity.setTemplateType("self");
        entity.setCategory(normalizeCategory(category));
        entity.setPanelStyle(pkg.panelStyle());
        entity.setPanelData(pkg.panelData());
        entity.setCharts(pkg.charts());
        entity.setSnapshot(pkg.snapshot());
        entity.setCreateBy(createBy);
        templateMapper.insert(entity);
        log.info("[importFromZip] 模板导入完成, id={}, name={}", entity.getId(), entity.getName());
        return TemplateVO.fromEntity(entity);
    }
    @Override
    @Transactional(rollbackFor = Exception.class)
    // by [GLM] ZR
    /**
    * 处理use模板。
     *
    * @param templateId 参数。
    * @param userId 参数。
    * @param username 参数。
    * @param realName 参数。
    * @return 结果。
     */
    public PanelVO useTemplate(Long templateId, Long userId, String username, String realName, String panelName) {
        log.info("[useTemplate] 使用模板, templateId={}, userId={}, panelName={}", templateId, userId, panelName);
        if (userId == null || userId <= 0) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或用户身份无效");
        }
        BiPanelTemplate template = templateMapper.selectById(templateId);
        if (template == null) {
            throw new BusinessException("模板不存在");
        }
        BiPanelGroup panel = new BiPanelGroup();
        panel.setId(IdUtil.nextId());
        // 同名唯一校验配套：自动命名（用户输入/模板名）撞本人名下重名时追加序号，避免使用模板被唯一校验拦截
        // // by [GLM] ZR
        // // by [GLM] CHB 同名判定按人（create_by=username），别人已用不追序号
        String baseName;
        if (panelName != null && !panelName.isBlank()) {
            baseName = panelName.trim();
        } else {
            baseName = template.getName();
        }
        String finalName = baseName;
        for (int n = 2; panelGroupMapper.countNameConflict(null, finalName, "panel", 0L, username) > 0; n++) {
            finalName = baseName + "(" + n + ")";
        }
        panel.setName(finalName);
        panel.setPid(0L);
        panel.setLevel(1);
        panel.setNodeType("panel");
        // by [GLM] CHB 等保遗留 #6：模板生成的大屏原先不记 create_by（成无主屏，
        // 任意人可改删）；现记录操作人（网关注入 X-Username），与 PanelServiceImpl#save 口径一致。
        panel.setCreateBy(username);
        panel.setUpdateBy(username);
        panel.setPanelStyle(template.getPanelStyle());
        panel.setPanelData(template.getPanelData());
        panel.setSnapshot(template.getSnapshot());
        panel.setStatus("draft");
        panel.setPublishScope("ALL");
        rebuildTemplateCharts(template, panel);
        panelGroupMapper.insert(panel);
        BiTemplateUsage usage = new BiTemplateUsage();
        usage.setId(IdUtil.nextId());
        usage.setTemplateId(templateId);
        usage.setPanelId(panel.getId());
        usage.setUserId(userId);
        usage.setUsername(username);
        usage.setRealName(realName);
        usage.setCreateTime(LocalDateTime.now(TimeZones.CN));
        templateUsageMapper.insert(usage);
        log.info("[useTemplate] 模板使用完成, templateId={}, newPanelId={}, name={}, userId={}",
                templateId, panel.getId(), panel.getName(), userId);
        return PanelVO.fromEntity(panel);
    }
    /** 按模板 charts 配置重建图表（生成新 ID），并重写 panelData 中的图表 ID 引用 */
    // by [GLM] ZR
    private void rebuildTemplateCharts(BiPanelTemplate template, BiPanelGroup panel) {
        String charts = template.getCharts();
        if (charts == null || charts.isBlank()) {
            return;
        }
        JsonNode chartsNode;
        try {
            chartsNode = objectMapper.readTree(charts);
        } catch (IOException e) {
            log.warn("[useTemplate] 模板 charts 配置解析失败，按无图表处理: {}", e.getMessage());
            return;
        }
        if (!chartsNode.isArray() || chartsNode.isEmpty()) {
            return;
        }
        // by [GLM] CHB Sonar S3776：数据集探测与单图构建提取为私有方法（降级口径不变）
        Map<Long, Boolean> datasetProbe = probeDatasets(chartsNode);
        LinkedHashMap<String, String> idMap = new LinkedHashMap<>();
        for (JsonNode cn : chartsNode) {
            long newId = IdUtil.nextId();
            insertRebuiltChart(template, cn, panel, newId, datasetProbe);
            JsonNode oldIdNode = cn.path("id");
            if (!oldIdNode.isMissingNode() && !oldIdNode.isNull()) {
                idMap.put(String.valueOf(oldIdNode.asLong()), String.valueOf(newId));
            }
        }
        panel.setPanelData(rewritePanelDataChartIds(panel.getPanelData(), idMap));
        log.info("[useTemplate] 模板图表重建完成, count={}, name={}", idMap.size(), panel.getName());
    }
    /**
     * 数据集存在性探测（按 tableId 去重，单次模板应用至多 N 次远程调用）：
     * 缺失（false）→ 图表保留但 customAttr 标记 unbound:true，前端渲染降级提示；
     * 无法判定（null，服务不可用）→ 不降级，保持图表原样由前端兜底。
     * // by [GLM] ZR（问题44：模板跨环境应用时数据集缺失整体失败）
     */
    private Map<Long, Boolean> probeDatasets(JsonNode chartsNode) {
        Map<Long, Boolean> datasetProbe = new LinkedHashMap<>();
        for (JsonNode cn : chartsNode) {
            Long tableId = longOrNull(cn, "tableId");
            if (tableId != null && !datasetProbe.containsKey(tableId)) {
                datasetProbe.put(tableId, dataWarehouseClient.datasetHasFields(tableId));
            }
        }
        return datasetProbe;
    }
    /** 单图重建落库；数据集缺失降级：不删除图表，customAttr 标记 unbound:true（前端渲染读取） */
    private void insertRebuiltChart(BiPanelTemplate template, JsonNode cn, BiPanelGroup panel,
                                    long newId, Map<Long, Boolean> datasetProbe) {
        BiChartView chart = new BiChartView();
        chart.setId(newId);
        chart.setPanelId(panel.getId());
        chart.setName(cn.path("name").asText("未命名图表"));
        chart.setTitle(textOrNull(cn, "title"));
        chart.setTableId(longOrNull(cn, "tableId"));
        chart.setType(cn.path("type").asText("bar"));
        chart.setRender(textOrNull(cn, "render"));
        chart.setXAxis(textOrNull(cn, "xAxis"));
        chart.setXAxisExt(textOrNull(cn, "xAxisExt"));
        chart.setYAxis(textOrNull(cn, "yAxis"));
        chart.setYAxisExt(textOrNull(cn, "yAxisExt"));
        chart.setCustomAttr(textOrNull(cn, "customAttr"));
        // 数据集缺失降级：不删除图表，customAttr 标记 unbound:true（前端渲染读取）
        if (chart.getTableId() != null && Boolean.FALSE.equals(datasetProbe.get(chart.getTableId()))) {
            chart.setCustomAttr(markChartUnbound(chart.getCustomAttr()));
            log.warn("[useTemplate] 模板图表绑定的数据集不存在，标记 unbound: templateId={}, tableId={}, chartName={}",
                    template.getId(), chart.getTableId(), chart.getName());
        }
        chart.setCustomStyle(textOrNull(cn, "customStyle"));
        chart.setCustomFilter(textOrNull(cn, "customFilter"));
        chart.setResultCount(intOrNull(cn, "resultCount"));
        chart.setRefreshEnable(intOrNull(cn, "refreshEnable"));
        chart.setRefreshTime(intOrNull(cn, "refreshTime"));
        chart.setLinkageConfig(textOrNull(cn, "linkageConfig"));
        chart.setJumpConfig(textOrNull(cn, "jumpConfig"));
        chart.setDrillConfig(textOrNull(cn, "drillConfig"));
        chart.setAdvancedConfig(textOrNull(cn, "advancedConfig"));
        chartViewMapper.insert(chart);
    }
    /** 将 panelData 里 order/layouts 的旧图表 ID 重写为新 ID（兼容对象布局与数组布局两种结构） */
    // by [GLM] ZR
    private String rewritePanelDataChartIds(String panelData, Map<String, String> idMap) {
        if (panelData == null || panelData.isBlank() || idMap.isEmpty()) {
            return panelData;
        }
        try {
            JsonNode root = objectMapper.readTree(panelData);
            // by [GLM] CHB Sonar S3776：对象/数组两种布局重写提取为私有方法（结构兼容口径不变）
            if (root.isObject() && root.path("order").isArray() && root.path("layouts").isObject()) {
                rewriteObjectLayout(root, idMap);
                return objectMapper.writeValueAsString(root);
            }
            if (root.isArray()) {
                ArrayNode arr = (ArrayNode) root;
                rewriteArrayIds(arr, idMap);
                return objectMapper.writeValueAsString(arr);
            }
        } catch (IOException e) {
            log.warn("[useTemplate] panelData 图表ID重写失败，保留原布局: {}", e.getMessage());
        }
        return panelData;
    }
    /** 对象布局重写：order 数组按 idMap 换新 ID，layouts 键名同步重命名 */
    private void rewriteObjectLayout(JsonNode root, Map<String, String> idMap) {
        ArrayNode order = (ArrayNode) root.get("order");
        for (int i = 0; i < order.size(); i++) {
            String mapped = idMap.get(order.get(i).asText());
            if (mapped != null) {
                order.set(i, TextNode.valueOf(mapped));
            }
        }
        ObjectNode layouts = (ObjectNode) root.get("layouts");
        List<String> keys = new ArrayList<>();
        layouts.fieldNames().forEachRemaining(keys::add);
        for (String key : keys) {
            String mapped = idMap.get(key);
            if (mapped != null) {
                JsonNode layout = layouts.get(key);
                layouts.remove(key);
                layouts.set(mapped, layout);
            }
        }
    }
    /** 数组布局重写：逐元素按 idMap 换新 ID */
    private void rewriteArrayIds(ArrayNode arr, Map<String, String> idMap) {
        for (int i = 0; i < arr.size(); i++) {
            String mapped = idMap.get(arr.get(i).asText());
            if (mapped != null) {
                arr.set(i, TextNode.valueOf(mapped));
            }
        }
    }
    private String textOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        return v.asText(null);
    }
    /**
     * 在图表 customAttr JSON 中写入 unbound:true（数据集缺失降级标记，前端渲染时读取）。
     * customAttr 缺失/非对象（空串、非法 JSON）时新建对象兜底，原非对象内容无法保留。
     * // by [GLM] ZR（问题44）
     */
    private String markChartUnbound(String customAttr) {
        try {
            ObjectNode node;
            if (customAttr == null || customAttr.isBlank()) {
                node = objectMapper.createObjectNode();
            } else {
                JsonNode parsed = objectMapper.readTree(customAttr);
                if (!parsed.isObject()) {
                    log.warn("[markChartUnbound] customAttr 非对象 JSON，降级时整体替换为 unbound 标记");
                    node = objectMapper.createObjectNode();
                } else {
                    node = (ObjectNode) parsed;
                }
            }
            node.put("unbound", true);
            return objectMapper.writeValueAsString(node);
        } catch (IOException e) {
            log.warn("[markChartUnbound] customAttr 解析失败，使用最小 unbound 标记: {}", e.getMessage());
            return "{\"unbound\":true}";
        }
    }
    private Long longOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        return v.asLong();
    }
    private Integer intOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        return v.asInt();
    }
    @Override
    // by [GLM] ZR
    // by [GLM] CHB COD-AUTH：使用清单暴露由模板生成的面板名（他人面板信息），
    // 先经轻量 selectMetaById 取模板归属，仅模板创建者（admin/历史无主同写口径）可查，其余 403。
    /**
    * 对Usages 执行列出 操作。
     *
    * @param templateId 参数。
    * @return 结果。
     */
    public List<TemplateUsageVO> listUsages(Long templateId, String operatorName) {
        log.info("[listUsages] 查询模板使用记录, templateId={}, operator={}", templateId, operatorName);
        BiPanelTemplate meta = templateMapper.selectMetaById(templateId);
        if (meta == null) {
            throw new BusinessException("模板不存在");
        }
        assureTemplateUsageReadAccess(meta, operatorName);
        // 每次使用一条记录（不做按用户去重，去重会让历史生成的大屏行丢失）
        // by [GLM] ZR
        List<BiTemplateUsage> usages = templateUsageMapper.selectByTemplateId(templateId);
        // // by [GLM] CHB 大屏名称批量查询，替代循环 selectById（N+1 且取整行大字段）
        List<Long> panelIds = usages.stream()
                .map(BiTemplateUsage::getPanelId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> panelNames = new HashMap<>();
        if (!panelIds.isEmpty()) {
            for (BiPanelGroup panel : panelGroupMapper.selectNamesByIds(panelIds)) {
                panelNames.put(panel.getId(), panel.getName());
            }
        }
        List<TemplateUsageVO> result = new ArrayList<>(usages.size());
        for (BiTemplateUsage usage : usages) {
            TemplateUsageVO vo = TemplateUsageVO.fromEntity(usage);
            // 联查生成的大屏名称（大屏删除后展示提示文案，使用记录仍保留）
            if (usage.getPanelId() != null) {
                vo.setPanelName(panelNames.getOrDefault(usage.getPanelId(), "（驾驶舱已删除）"));
            }
            result.add(vo);
        }
        return result.stream()
                .sorted(Comparator.comparing(TemplateUsageVO::getUsedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }
    /**
     * 删除模板。
     * // by [GLM] CHB P0-4 IDOR：原实现任意有模块权限的用户可删他人模板，
     * 现保留"系统模板不可删"守卫，另加创建者归属校验——仅创建者本人或 admin 可删；
     * 历史无主模板（createBy 为空）放行，与 PanelServiceImpl#assureWriteAccess 口径一致。
     */
    @Override
    public void delete(Long id, String operatorName) {
        log.info("[delete] 删除模板, id={}, operator={}", id, operatorName);
        BiPanelTemplate entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("模板不存在");
        }
        if ("system".equals(entity.getTemplateType())) {
            throw new BusinessException("系统预置模板不能删除");
        }
        assureTemplateWriteAccess(entity, operatorName);
        templateMapper.deleteById(id);
        log.info("[delete] 删除模板: id={}, name={}", entity.getId(), entity.getName());
    }
    /**
     * 校验并规范化模板分类：空值→null（未分类），非法值抛 400。
     * 与前端模板市场分类页签 ops/overview/monitor 对齐，防止任意字符串落库。
     * // by [GLM] CHB
     */
    private static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        String normalized = category.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CATEGORIES.contains(normalized)) {
            throw new BusinessException(HTTP_BAD_REQUEST, "无效的模板分类");
        }
        return normalized;
    }
    /**
     * 模板写操作归属校验（delete 与 save 更新分支共用）：仅创建者本人或 admin 可操作；
     * 历史无主模板（createBy 为空）放行，与 PanelServiceImpl#assureWriteAccess 口径一致。
     * // by [GLM] CHB（自 delete 内联校验抽取，save 更新分支复用）
     * // by [GLM] CHB COD-AUTH：归属比较加 trim + 非空白（与 PanelServiceImpl#isEditableBy
     * 同一判定语义；本模块保留 admin 豁免与无主放行，故不走 panelService.isEditableBy 直接判定）
     */
    private void assureTemplateWriteAccess(BiPanelTemplate entity, String operatorName) {
        String owner = entity.getCreateBy();
        // 历史无主模板（createBy 为空）放行，保持既有口径
        if (owner == null || owner.isBlank() || isSameIdentity(owner, operatorName) || "admin".equals(operatorName)) {
            return;
        }
        log.warn("【等保】模板写操作所有权拦截: operator={}, owner={}, templateId={}", operatorName, owner, entity.getId());
        throw new BusinessException(HTTP_FORBIDDEN, "仅模板创建者可执行该操作");
    }
    /**
     * 模板使用记录读归属校验（/usages）：口径与写操作一致——创建者本人 / admin / 历史无主放行，其余 403。
     * // by [GLM] CHB COD-AUTH（读路径 IDOR：防枚举他人用模板生成的面板）
     */
    private void assureTemplateUsageReadAccess(BiPanelTemplate entity, String operatorName) {
        String owner = entity.getCreateBy();
        // 历史无主模板（createBy 为空）与 admin 豁免同写口径
        if (owner == null || owner.isBlank() || isSameIdentity(owner, operatorName) || "admin".equals(operatorName)) {
            return;
        }
        log.warn("【等保】模板使用记录读拦截: operator={}, owner={}, templateId={}", operatorName, owner, entity.getId());
        throw new BusinessException(HTTP_FORBIDDEN, "仅模板创建者可查看使用记录");
    }
    /**
     * 归属同一性判定：双方 trim 后非空白且相等（空白两侧不再视为同一人）。
     * // by [GLM] CHB COD-AUTH
     */
    private static boolean isSameIdentity(String owner, String operatorName) {
        if (owner == null || operatorName == null) {
            return false;
        }
        String o = owner.trim();
        String p = operatorName.trim();
        return !o.isEmpty() && !p.isEmpty() && o.equals(p);
    }
    /**
     * 写路径操作人身份强制：operatorName 缺失即 401，杜绝 create_by 落 NULL 或请求体伪造值。
     * // by [GLM] CHB COD-AUTH
     */
    private static String requireOperatorName(String operatorName) {
        if (operatorName == null || operatorName.isBlank()) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或缺少用户身份");
        }
        return operatorName;
    }
    /**
     * 应用模板到大屏（覆写大屏画布）。
     * // by [GLM] CHB P0-4 IDOR（COD-GEN-11，渗透用例 406）：
     * 原实现任意有模块权限的用户可覆写他人大屏画布，应用前先复用 assureWriteAccess
     * 校验目标大屏写权限（创建者本人/admin/历史无主大屏）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyToPanel(Long templateId, Long panelId, String operatorName) {
        log.info("[applyToPanel] 应用模板到大屏, templateId={}, panelId={}, operator={}", templateId, panelId, operatorName);
        BiPanelTemplate template = templateMapper.selectById(templateId);
        if (template == null) {
            throw new BusinessException("模板不存在");
        }
        panelService.assureWriteAccess(panelId, operatorName);
        BiPanelGroup panel = panelGroupMapper.selectById(panelId);
        if (panel == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        if (template.getPanelStyle() != null) {
            panel.setPanelStyle(template.getPanelStyle());
        }
        if (template.getPanelData() != null) {
            panel.setPanelData(template.getPanelData());
        }
        panelGroupMapper.updateById(panel);
        log.info("[applyToPanel] 应用模板完成, templateId={}, panelId={}", templateId, panelId);
    }
}
