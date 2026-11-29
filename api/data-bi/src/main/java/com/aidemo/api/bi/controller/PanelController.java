// by [GLM] CHB - Sonar S1068/S1192：删除未用注入字段 chartService；重复字面量提取常量
// by [GLM] CHB
// by [GLM] CHB COD-AUTH 读路径 IDOR 收口：/share/list 补大屏写权限校验
//（分享配置属创建者管理）、/home-scope/list 操作人必填且按大屏创建者隔离回传、detail 草稿校验收编至 service
// by [GLM] CHB URL去ID：含 ID 类参数的 GET（detail、published、published/chart-data、
// export-template、publish-info、link、share、refs/by-dataset）翻转为 POST + JSON body；
// 其中 GET /link 与 GET /share 因既有 POST /link（铸造）、POST /share（分享）占用同路径，
// 分别改子路径 /link/query、/share/list（裸路径 api_path 前缀匹配覆盖，零种子改动）；
// /tree、/my-published、/home、/home-scope/list 无 ID 类参数保持 GET（契约豁免）
package com.aidemo.api.bi.controller;
import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.service.FilterService;
import com.aidemo.api.bi.util.PanelTemplateZipUtil;
import com.aidemo.api.bi.service.LinkService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.service.ShareService;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.DatasetIdSo;
import com.aidemo.api.bi.vo.FilterVO;
import com.aidemo.api.bi.vo.HomeScopeDeleteRequest;
import com.aidemo.api.bi.vo.HomeScopeRequest;
import com.aidemo.api.bi.vo.HomeScopeVO;
import com.aidemo.api.bi.vo.IdSo;
import com.aidemo.api.bi.vo.LinkRequest;
import com.aidemo.api.bi.vo.LinkVO;
import com.aidemo.api.bi.vo.PanelIdSo;
import com.aidemo.api.bi.vo.PanelRequest;
import com.aidemo.api.bi.vo.PanelViewChartRequest;
import com.aidemo.api.bi.vo.PanelViewRequest;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.PublishedChartQuerySo;
import com.aidemo.api.bi.vo.PublishRequest;
import com.aidemo.api.bi.vo.ShareRequest;
import com.aidemo.api.bi.vo.ShareVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
/**
 * 数据大屏（驾驶舱）REST 控制器：大屏 CRUD、发布与授权、公开链接、分享与引用查询端点。
 * 身份上下文依赖网关注入的 X-User-Id / X-Operator-Name / X-Username 头；写路径先控制器校验、服务层二次校验。
 */
@Slf4j
@Tag(name = "大屏管理", description = "数据大屏CRUD与发布管理")
@RestController
@RequestMapping("/api/bi/panel")
@RequiredArgsConstructor
public class PanelController {
    // by [GLM] CHB Sonar S1192：重复字面量提取常量（图表配置键名）
    private static final String KEY_CUSTOM_FILTER = "customFilter";
    private static final String KEY_X_AXIS = "xAxis";
    private static final String KEY_RESULT_COUNT = "resultCount";
    // by [Codex] CHB Sonar S109：HTTP 状态码语义常量
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final int HTTP_FORBIDDEN = 403;
    private static final int HTTP_BAD_REQUEST = 400;
    private final PanelService panelService;
    private final ObjectMapper objectMapper;
    private final LinkService linkService;
    private final ShareService shareService;
    private final FilterService filterService;
    private final DataWarehouseClient dataWarehouseClient;
    /**
     * 大屏目录树。豁免：keyword 非 ID 类参数，保持 GET（契约豁免清单）。
     * 目录树按操作人可见性过滤：草稿仅创建者可见、已发布按发布范围；无身份头时 fail-closed（仅 ALL 范围发布看板可见）。
     *
     * @param keyword      目录树名称过滤关键字（可空）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @param userId       网关注入的用户 ID（可空，解析失败按 null 处理）
     * @return 当前用户可见的大屏目录树
     */
    @Operation(summary = "大屏目录树")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏目录树")
    // by [GLM] CHB 目录树按操作人可见性过滤：草稿仅创建者可见、已发布按发布范围；
    // 节点回传 canEdit 供前端隐藏写操作入口。无身份头时按未登录口径 fail-closed（仅 ALL 范围发布看板可见）。
    /**
    * 处理目录树。
     *
    * @param keyword 参数。
    * @param operatorName 参数。
    * @param username 参数。
    * @return 结果。
     */
    @GetMapping("/tree")
    public Result<List<PanelVO>> tree(@RequestParam(required = false) String keyword,
                                      @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                      @RequestHeader(value = "X-Username", required = false) String username,
                                      @RequestHeader(value = "X-User-Id", required = false) String userId) {
        log.info("[PanelController#tree] GET /api/bi/panel/tree, keyword={}", keyword);
        return Result.success(panelService.tree(keyword, operator(operatorName, username), parseUserIdOrNull(userId)));
    }
    /** X-User-Id 解析失败按 null 处理（目录树读接口，发布范围 EXISTS 自然不命中） // by [GLM] CHB */
    private static Long parseUserIdOrNull(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(userId);
            return positiveOrNull(parsed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** X-User-Id 仅接受正整数；非法值按 null 处理（目录树读接口）。 */
    private static Long positiveOrNull(long parsed) {
        if (parsed > 0) {
            return parsed;
        }
        return null;
    }
    /**
     * 大屏详情。URL去ID：GET id → POST body IdSo；草稿读私有（非创建者读他人草稿 403）并回传 canEdit。
     *
     * @param so           请求体（大屏 ID）
     * @param userId       网关注入的用户 ID（可空）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 大屏详情（含 canEdit 标注）
     */
    @Operation(summary = "大屏详情")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏详情")
    // by [GLM] CHB 草稿读私有（非创建者读他人草稿 403，封编辑器 URL 直达）+ 回传 canEdit
    // by [GLM] CHB COD-AUTH：草稿读私有校验收编至 PanelService#getById（服务层强制，
    // 发布范围校验仍在控制器先做），operator 继续用于 canEdit 标注
    /**
    * 对按ID 执行获取 操作。
     *
    * @param so 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/detail")
    public Result<PanelVO> getById(@Valid @RequestBody IdSo so,
                                   @RequestHeader(value = "X-User-Id", required = false) String userId,
                                   @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                   @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#getById] POST /api/bi/panel/detail, id={}", so.getId());
        String operator = operator(operatorName, username);
        panelService.ensurePanelReadAccess(so.getId(), requireAuthenticatedUserId(userId));
        PanelVO vo = panelService.getById(so.getId(), operator);
        vo.setCanEdit(panelService.isEditableBy(vo.getCreateBy(), operator));
        return Result.success(vo);
    }
    /**
     * 当前用户可查看的已发布看板。豁免：仅 X-User-Id 头，无 URL ID 参数，保持 GET（契约豁免清单）。
     *
     * @param userId 网关注入的用户 ID（必填）
     * @return 该用户获准查看的已发布大屏列表
     */
    @Operation(summary = "当前用户可查看的已发布看板")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询当前用户获准的发布大屏")
    @GetMapping("/my-published")
    public Result<List<PanelVO>> myPublished(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.listPublishedForUser(requireAuthenticatedUserId(userId)));
    }
    /** 按当前用户授权查看已发布看板。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    /**
    * 处理已发布按ID。
     *
    * @param so 参数。
    * @return 结果。
     */
    @Operation(summary = "按当前用户授权查看已发布看板")
    @OperationLog(module = "数据大屏", operation = "查看", description = "按授权查看发布大屏")
    @PostMapping("/published")
    public Result<PanelVO> publishedById(@Valid @RequestBody IdSo so,
                                         @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.getPublishedForUser(so.getId(), requireAuthenticatedUserId(userId)));
    }
    private static Long requireAuthenticatedUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或缺少用户身份");
        }
        try {
            long parsed = Long.parseLong(userId);
            if (parsed <= 0) {
                throw new NumberFormatException("user id must be positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "用户身份无效");
        }
    }
    /**
     * 【等保2.0】取网关注入的操作人名（X-Operator-Name，兜底 X-Username），
     * 用于大屏写操作的所有权校验与 create_by/update_by 记录。头由网关剥离重写，客户端无法伪造。
     */
    private static String operator(String operatorName, String username) {
        if (operatorName != null && !operatorName.isBlank()) {
            return operatorName;
        }
        return username;
    }
    /**
     * 按当前用户授权获取已发布看板图表数据。URL去ID：GET panelId+chartId+customFilter → POST body PublishedChartQuerySo。
     *
     * @param so           请求体（看板 ID、图表 ID、自定义过滤）
     * @param userId       网关注入的用户 ID（必填，取数身份注入）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 图表查询结果
     */
    @Operation(summary = "按当前用户授权获取已发布看板图表数据")
    @OperationLog(module = "数据大屏", operation = "查询", description = "按授权查询发布大屏图表数据")
    @PostMapping("/published/chart-data")
    public Result<Map<String, Object>> publishedChartData(
            @Valid @RequestBody PublishedChartQuerySo so,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        Long panelId = so.getPanelId();
        Long chartId = so.getChartId();
        panelService.ensurePublishedAccess(panelId, requireAuthenticatedUserId(userId));
        // 草稿/发布分离：读发布冻结的图表配置（历史发布无冻结内容时回退实时行） // by [GLM] ZR
        ChartVO chart = panelService.getPublishedChartVO(panelId, chartId);
        if (chart == null) {
            throw new BusinessException(HTTP_FORBIDDEN, "图表不属于该看板或未发布");
        }
        Map<String, Object> emptyIfUnbound = emptyResultIfDatasetUnbound(chart);
        if (emptyIfUnbound != null) {
            return Result.success(emptyIfUnbound);
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        String customFilter = so.getCustomFilter();
        if (customFilter != null && !customFilter.isBlank()) {
            query.put(KEY_CUSTOM_FILTER, customFilter);
        }
        // 带用户身份取数：SQL 数据集系统参数注入需要用户上下文（匿名会被 warehouse 拒绝）
        // // by [GLM] ZR（问题31：原匿名调用）
        return Result.success(dataWarehouseClient.getChartData(query, userId, operator(operatorName, username)));
    }
    /**
     * 发布大屏图表下钻查询：body 覆盖 xAxis/customFilter（下钻语义在 ViewPanel 前端构建），
     * 鉴权与图表归属校验同 publishedChartData。
     *
     * @param drillRequest 下钻请求体（panelId/chartId/xAxis/customFilter/resultCount）
     * @param userId       网关注入的用户 ID（必填）
     * @param operatorName 网关注入的操作人名（可空）
     * @return 图表下钻查询结果
     */
    @OperationLog(module = "数据分析", operation = "下钻", description = "发布态图表数据下钻")
    @PostMapping("/published/chart-data/drill")
    public Result<Map<String, Object>> publishedChartDrill(
            @RequestBody Map<String, Object> drillRequest,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName) {
        // Sonar S2259：drillRequest 可能为 null（@RequestBody 反序列化空体时），空 Map 兜底；
        // 与 linkedChartDrill 同款防线，后续 remove/get 不再逐点判空
        Map<String, Object> body;
        if (drillRequest == null) {
            body = new HashMap<>();
        } else {
            body = drillRequest;
        }
        Long panelId = parseRequiredId(body.remove("panelId"), "看板ID");
        Long chartId = parseRequiredId(body.remove("chartId"), "图表ID");
        panelService.ensurePublishedAccess(panelId, requireAuthenticatedUserId(userId));
        // 草稿/发布分离：读发布冻结的图表配置（历史发布无冻结内容时回退实时行） // by [GLM] ZR
        ChartVO chart = panelService.getPublishedChartVO(panelId, chartId);
        if (chart == null) {
            throw new BusinessException(HTTP_FORBIDDEN, "图表不属于该看板或未发布");
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        if (body.get(KEY_X_AXIS) != null) {
            query.put(KEY_X_AXIS, body.get(KEY_X_AXIS));
        }
        if (body.get(KEY_CUSTOM_FILTER) != null) {
            query.put(KEY_CUSTOM_FILTER, body.get(KEY_CUSTOM_FILTER));
        }
        if (body.get(KEY_RESULT_COUNT) != null) {
            query.put(KEY_RESULT_COUNT, body.get(KEY_RESULT_COUNT));
        }
        // 带用户身份取数：SQL 数据集系统参数注入需要用户上下文 // by [GLM] ZR（问题31：原 userId 传 null）
        return Result.success(dataWarehouseClient.getChartData(query, userId, operatorName));
    }
    /**
     * 未绑定数据集的图表（编辑器中新建尚未配置数据源）：返回空数据集结果而非报错，
     * 避免查看页因单个未配置图表整体加载失败。返回 null 表示已绑定，可正常查询。
     */
    private static Map<String, Object> emptyResultIfDatasetUnbound(ChartVO chart) {
        if (chart.getTableId() != null) {
            return null;
        }
        Map<String, Object> empty = new HashMap<>();
        empty.put("fields", List.of());
        empty.put("data", List.of());
        empty.put("total", 0);
        return empty;
    }

    /** 按图表 ID 从看板图表列表查找；列表为空或未命中返回 null。 */
    private static ChartVO findChartById(PanelVO linkedPanel, Long chartId) {
        List<ChartVO> charts = linkedPanel.getCharts();
        if (charts == null) {
            return null;
        }
        return charts.stream()
                .filter(item -> Objects.equals(chartId, item.getId()))
                .findFirst()
                .orElse(null);
    }
    private Map<String, Object> buildChartDataQuery(ChartVO chart) {
        Map<String, Object> query = new HashMap<>();
        query.put("datasetId", chart.getTableId());
        query.put("type", chart.getType());
        query.put(KEY_X_AXIS, chart.getXAxis());
        query.put("yAxis", chart.getYAxis());
        query.put(KEY_CUSTOM_FILTER, chart.getCustomFilter());
        query.put(KEY_RESULT_COUNT, chart.getResultCount());
        // SQL 数据集 ${} 参数透传（图表 customAttr.sqlParams，[{name,value}]）
        // // by [GLM] ZR（问题44：发布/链接查看页原不传 params，editor 级参数直接被拒）
        Map<String, String> sqlParams = parseSqlParams(chart.getCustomAttr());
        if (!sqlParams.isEmpty()) {
            query.put("params", sqlParams);
        }
        return query;
    }
    /**
     * 解析图表 customAttr JSON 中的 sqlParams 数组（[{name,value}]）→ Map；
     * customAttr 缺失/非 JSON/无 sqlParams 时返回空 Map（不参与注入）。
     * // by [GLM] ZR（问题44：发布/链接查看页 SQL 数据集参数透传）
     */
    private Map<String, String> parseSqlParams(String customAttr) {
        Map<String, String> params = new HashMap<>();
        if (customAttr == null || customAttr.isBlank()) {
            return params;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode arr = objectMapper.readTree(customAttr).path("sqlParams");
            putSqlParamEntries(params, arr);
        } catch (Exception e) {
            log.warn("[buildChartDataQuery] 解析 customAttr.sqlParams 失败，忽略参数透传: {}", e.getMessage());
        }
        return params;
    }
    /**
     * S1541 拆分辅助：sqlParams 数组逐条写入 params（name 空白跳过）。
     * // by [GLM] CHB
     */
    private static void putSqlParamEntries(Map<String, String> params, com.fasterxml.jackson.databind.JsonNode arr) {
        if (arr == null || !arr.isArray() || arr.isEmpty()) {
            return;
        }
        for (com.fasterxml.jackson.databind.JsonNode item : arr) {
            String name = item.path("name").asText("");
            if (!name.isBlank()) {
                params.put(name, item.path("value").asText(""));
            }
        }
    }
    /**
     * 从请求体读取必填主键：POST 接口原路径参数改由 body 承载后的统一校验。
     */
    private static Long parseRequiredId(Object value, String label) {
        if (value == null || String.valueOf(value).isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, label + "不能为空");
        }
        try {
            long parsed;
            if (value instanceof Number number) {
                parsed = number.longValue();
            } else {
                parsed = Long.parseLong(String.valueOf(value));
            }
            if (parsed <= 0) {
                throw new NumberFormatException("id must be positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(HTTP_BAD_REQUEST, label + "格式无效");
        }
    }
    /**
     * 从请求体读取必填字符串参数（如公开链接 linkId）。
     */
    private static String requireBodyString(Object value, String label) {
        String text = null;
        if (value != null) {
            text = String.valueOf(value);
        }
        if (text == null || text.isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, label + "不能为空");
        }
        return text;
    }

    /** 读取请求体字段值；body 为 null 或键缺失时返回 null（由调用方校验）。 */
    private static Object bodyValue(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        return body.get(key);
    }
    /**
     * 创建大屏。
     *
     * @param request      大屏创建请求
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "创建大屏")
    @OperationLog(module = "数据大屏", operation = "新增", description = "创建数据大屏")
    @PostMapping("/save")
    public Result<Void> save(@RequestBody PanelRequest request,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#save] POST /api/bi/panel/save, name={}", request.getName());
        panelService.save(request, operator(operatorName, username));
        return Result.success();
    }
    /**
     * 更新大屏（含画布大字段重写）。
     *
     * @param request      大屏更新请求（必含 id）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "更新大屏")
    @OperationLog(module = "数据大屏", operation = "编辑", description = "更新数据大屏")
    @PostMapping("/update")
    public Result<Void> update(@RequestBody PanelRequest request,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getId() == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "看板ID不能为空");
        }
        log.info("[PanelController#update] POST /api/bi/panel/update, id={}", request.getId());
        panelService.update(request.getId(), request, operator(operatorName, username));
        return Result.success();
    }
    /**
     * 轻量改名（body: {id, name}）：只更新名称与审计字段，跳过 update 的画布大字段重写；
     * 服务层先做所有权校验（assureWriteAccess，与 update 同口径），名称冲突校验保留。
     * // by [GLM] ZR（问题16）：目录树内联改名走专用轻量端点，避免全量 update 携带画布大字段
     *
     * @param body         请求体（id、name）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "重命名驾驶舱")
    @OperationLog(module = "数据大屏", operation = "编辑", description = "重命名驾驶舱")
    // by [GLM] ZR（问题16）：目录树内联改名走专用轻量端点，避免全量 update 携带画布大字段
    /**
    * 处理rename。
     *
    * @param String 参数。
    * @param body 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/rename")
    public Result<Void> rename(@RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        Long id = parseRequiredId(bodyValue(body, "id"), "看板ID");
        String name = requireBodyString(bodyValue(body, "name"), "驾驶舱名称");
        log.info("[PanelController#rename] POST /api/bi/panel/rename, id={}", id);
        panelService.renamePanel(id, name, operator(operatorName, username));
        return Result.success();
    }
    /**
     * 设为系统首页驾驶舱（语义等同发布，服务层先做大屏所有权校验）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "设为系统首页驾驶舱")
    @OperationLog(module = "数据大屏", operation = "设为首页", description = "设置系统首页驾驶舱")
    // by [GLM] CHB 等保遗留 #6：全局首页影响所有用户，语义等同 publish，
    // 服务层先做大屏所有权校验（创建者本人/admin），操作人取网关注入头。
    @PostMapping("/set-home")
    // by [GLM] ZR
    /**
    * 对首页 执行设置 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<Void> setHome(@RequestBody IdSo so,
                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#setHome] POST /api/bi/panel/set-home, id={}", so.getId());
        panelService.setHomePanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
     * 设为系统内置默认驾驶舱（服务层先校验所有权）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @OperationLog(module = "驾驶舱管理", operation = "设为默认驾驶舱", description = "设置系统内置默认驾驶舱")
    @Operation(summary = "设为默认驾驶舱")
    // by [GLM] CHB 等保遗留 #6：改全局默认驾驶舱语义等同 publish，服务层先校验所有权。
    // by [GLM] ZR
    /**
    * 对默认大屏 执行设置 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/set-default")
    public Result<Void> setDefaultPanel(@RequestBody IdSo so,
                                        @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                        @RequestHeader(value = "X-Username", required = false) String username) {
        panelService.setDefaultPanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
     * 取消系统内置默认驾驶舱（服务层先校验所有权）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @OperationLog(module = "驾驶舱管理", operation = "取消默认驾驶舱", description = "取消系统内置默认驾驶舱")
    @Operation(summary = "取消默认驾驶舱")
    // by [GLM] CHB 等保遗留 #6：同 set-default，服务层先校验所有权。
    // by [GLM] ZR
    /**
    * 处理unset默认大屏。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/unset-default")
    public Result<Void> unsetDefaultPanel(@Valid @RequestBody IdSo so,
                                          @RequestHeader(value = "X-Operator-Name", required = false)
                                          String operatorName,
                                          @RequestHeader(value = "X-Username", required = false) String username) {
        panelService.unsetDefaultPanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
     * 查询系统首页驾驶舱。豁免：仅 X-User-Id 头，无 URL ID 参数，保持 GET（契约豁免清单）。
     *
     * @param userId 网关注入的用户 ID（必填）
     * @return 系统首页大屏详情
     */
    @Operation(summary = "查询系统首页驾驶舱")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询系统首页驾驶舱")
    @GetMapping("/home")
    // by [GLM] ZR
    /**
    * 处理首页。
     *
    * @return 结果。
     */
    public Result<PanelVO> home(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.getHomePanelForUser(requireAuthenticatedUserId(userId)));
    }
    /**
     * 导出大屏为模板压缩包。URL去ID：GET id → POST body IdSo；导出前服务层先做所有权校验。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @param response     HTTP 响应（流式输出 zip）
     * @throws IOException 模板压缩包写出失败
     */
    @Operation(summary = "导出大屏为模板压缩包")
    @OperationLog(module = "数据大屏", operation = "导出", description = "导出大屏模板压缩包")
    @PostMapping("/export-template")
    // by [GLM] ZR
    // by [GLM] CHB P0-4 IDOR：导出含画布/图表完整配置，属属主操作，
    // 先做所有权校验（创建者/admin），防止越权打包他人大屏内容。
    /**
    * 对模板 执行导出 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @param username 参数。
     */
    public void exportTemplate(@Valid @RequestBody IdSo so,
                               @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                               @RequestHeader(value = "X-Username", required = false) String username,
                               HttpServletResponse response) throws IOException {
        log.info("[PanelController#exportTemplate] POST /api/bi/panel/export-template, id={}", so.getId());
        String operator = operator(operatorName, username);
        panelService.assureWriteAccess(so.getId(), operator);
        PanelVO panel = panelService.getById(so.getId(), operator);
        String panelName;
        if (panel.getName() == null) {
            panelName = "panel";
        } else {
            panelName = panel.getName();
        }
        String fileName = URLEncoder.encode(panelName + "-模板.zip", StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        PanelTemplateZipUtil.writeZip(panel, objectMapper, response.getOutputStream());
    }
    /**
     * 删除大屏（服务层先做所有权校验）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "删除大屏")
    @OperationLog(module = "数据大屏", operation = "删除", description = "删除数据大屏")
    @PostMapping("/delete")
    // by [GLM] ZR（修复：原实现只打日志直接返回，未执行删除）
    /**
    * 对目标数据 执行删除 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<Void> delete(@Valid @RequestBody IdSo so,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#delete] POST /api/bi/panel/delete, id={}", so.getId());
        panelService.delete(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
     * 按作用域设置首页驾驶舱（全局/角色组/个人；服务层先做大屏所有权校验，USER 作用域绑本人免校验）。
     *
     * @param request      首页作用域绑定请求（panelId/scopeType/scopeId）
     * @param userId       网关注入的用户 ID（必填）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "按作用域设置首页驾驶舱（全局/角色组/个人）")
    @OperationLog(module = "数据大屏", operation = "设为首页", description = "按作用域设置首页驾驶舱")
    // by [GLM] CHB 等保遗留 #6：改全局/角色组/他人个人首页语义等同 publish，
    // 服务层先做大屏所有权校验；USER 作用域绑本人（自助）免校验。
    @PostMapping("/home-scope")
    // by [GLM] ZR
    // by [GLM] CHB 补 @Valid 使 HomeScopeRequest 注解校验生效（与 deleteHomeScope 对齐）
    /**
    * 对首页作用域 执行设置 操作。
     *
    * @param request 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<Void> setHomeScope(@Valid @RequestBody HomeScopeRequest request,
                                     @RequestHeader(value = "X-User-Id", required = false) String userId,
                                     @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                     @RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getPanelId() == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "看板ID不能为空");
        }
        log.info("[PanelController#setHomeScope] POST /api/bi/panel/home-scope, panelId={}, scopeType={}, scopeId={}",
                request.getPanelId(), request.getScopeType(), request.getScopeId());
        panelService.setHomeScope(request.getPanelId(), request, requireAuthenticatedUserId(userId),
                operator(operatorName, username));
        return Result.success();
    }
    /**
     * 查询首页作用域绑定列表。豁免：无任何参数，保持 GET（契约豁免清单）。
     * 操作人必填（缺失 401）；服务层按绑定大屏的创建者隔离回传，他人面板的绑定不外泄。
     *
     * @param operatorName 网关注入的操作人名（必填）
     * @param username     操作人名兜底（可空）
     * @return 首页作用域绑定列表
     */
    @Operation(summary = "查询首页作用域绑定列表")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询首页作用域绑定列表")
    // by [GLM] CHB COD-AUTH：调用方核查结论——仅角色组管理配置页 RoleGroupList.vue 使用
    //（首页渲染走 GET /home 三级解析，不读此列表），属管理配置读端点；operator 必填（缺失 401），
    // 服务层按绑定大屏的创建者隔离回传（isEditableBy），他人面板的绑定不再泄露给其他管理员。
    @GetMapping("/home-scope/list")
    // by [GLM] ZR
    /**
    * 对首页Scopes 执行列出 操作。
     *
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<List<HomeScopeVO>> listHomeScopes(
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        String operator = operator(operatorName, username);
        if (operator == null || operator.isBlank()) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或缺少用户身份");
        }
        return Result.success(panelService.listHomeScopes(operator));
    }
    /**
     * 解除首页作用域绑定（ROLE_GROUP 绑定前服务层反查大屏做所有权校验；USER 作用域仅本人可解除）。
     *
     * @param request      解除请求（scopeType/scopeId）
     * @param userId       网关注入的用户 ID（必填）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "解除首页作用域绑定")
    @OperationLog(module = "数据大屏", operation = "解除首页", description = "解除首页作用域绑定")
    // by [GLM] CHB 等保遗留 #6：解除 ROLE_GROUP 绑定前服务层先反查
    // 绑定大屏并做所有权校验；USER 作用域保留仅本人解除。
    // by [GLM] CHB 解除接口改用 HomeScopeDeleteRequest（scopeType+scopeId），
    // 不再复用 HomeScopeRequest——其 panelId @NotNull 误伤解除接口（大屏ID不能为空）。
    @PostMapping("/home-scope/delete")
    // by [GLM] ZR
    /**
    * 对首页作用域 执行删除 操作。
     *
    * @param request 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<Void> deleteHomeScope(@Valid @RequestBody HomeScopeDeleteRequest request,
                                        @RequestHeader(value = "X-User-Id", required = false) String userId,
                                        @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                        @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#deleteHomeScope] POST /api/bi/panel/home-scope/delete, scopeType={}, scopeId={}",
                request.getScopeType(), request.getScopeId());
        panelService.deleteHomeScope(request.getScopeType(), request.getScopeId(), requireAuthenticatedUserId(userId),
                operator(operatorName, username));
        return Result.success();
    }
    /**
     * 发布大屏（发布/改授权名单等同编辑大屏，服务层先做所有权校验）。
     *
     * @param request      发布请求（id、scope）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "发布大屏")
    @OperationLog(module = "数据大屏", operation = "发布", description = "发布数据大屏")
    // by [GLM] CHB P0-4 IDOR：发布/改授权名单等同编辑大屏，服务层先做所有权校验。
    /**
    * 处理发布。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/publish")
    public Result<Void> publish(@RequestBody(required = false) PublishRequest request,
                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                @RequestHeader(value = "X-Username", required = false) String username) {
        if (request == null || request.getId() == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "看板ID不能为空");
        }
        log.info("[PanelController#publish] POST /api/bi/panel/publish, id={}, scope={}",
                request.getId(), request.getScope());
        panelService.publish(request.getId(), request, operator(operatorName, username));
        return Result.success();
    }
    /**
     * 查询发布范围与授权名单（属大屏属主信息，服务层先做所有权校验）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 发布范围与授权名单
     */
    @Operation(summary = "查询发布范围与授权名单")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏发布范围与授权名单")
    // by [GLM] ZR
    // by [GLM] CHB P0-4 IDOR：发布配置（授权名单）属大屏属主信息，
    // 先做所有权校验（创建者/admin），防止越权探测他人大屏的授权对象。
    // by [GLM] CHB URL去ID：GET id → POST body IdSo
    /**
    * 处理发布Info。
     *
    * @param so 参数。
    * @param operatorName 参数。
     */
    @PostMapping("/publish-info")
    public Result<Map<String, Object>> publishInfo(@Valid @RequestBody IdSo so,
                                                   @RequestHeader(value = "X-Operator-Name", required = false)
                                                   String operatorName,
                                                   @RequestHeader(value = "X-Username", required = false)
                                                   String username) {
        log.info("[PanelController#publishInfo] POST /api/bi/panel/publish-info, id={}", so.getId());
        panelService.assureWriteAccess(so.getId(), operator(operatorName, username));
        return Result.success(panelService.getPublishInfo(so.getId()));
    }
    /**
     * 取消发布大屏（服务层先做所有权校验）。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "取消发布")
    @OperationLog(module = "数据大屏", operation = "取消发布", description = "取消发布数据大屏")
    // by [GLM] CHB P0-4 IDOR：取消发布等同编辑大屏，服务层先做所有权校验。
    /**
    * 处理unpublish。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/unpublish")
    public Result<Void> unpublish(@RequestBody IdSo so,
                                  @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                  @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#unpublish] POST /api/bi/panel/unpublish, id={}, operator={}",
                so.getId(), operator(operatorName, username));
        panelService.unpublish(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    // ── 公开链接 ──
    /**
     * 获取或创建公开链接（token 即免登录凭证，铸造等同发布操作，服务层二次校验兜底）。
     *
     * @param request       链接创建请求（panelId）
     * @param userId        网关注入的用户 ID（必填）
     * @param username      操作人名兜底（可空）
     * @param operatorName  网关注入的操作人名（可空）
     * @param authorization 原始 Authorization 头（透传 warehouse 身份签名）
     * @return 公开链接信息
     */
    @Operation(summary = "获取或创建公开链接")
    @OperationLog(module = "数据大屏", operation = "创建链接", description = "获取或创建公开链接")
    // by [GLM] CHB P0-1 IDOR：公开链接 token 即免登录凭证，铸造/改写等同发布操作，
    // 先校验调用者对大屏的写权限（LinkServiceImpl#getOrCreate 内还有一次服务层校验兜底）。
    /**
    * 对Or创建链接 执行获取 操作。
     *
    * @param request 参数。
    * @param userId 参数。
    * @param username 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/link")
    public Result<LinkVO> getOrCreateLink(@RequestBody LinkRequest request,
                                         @RequestHeader(value = "X-User-Id", required = false) String userId,
                                         @RequestHeader(value = "X-Username", required = false) String username,
                                         @RequestHeader(value = "X-Operator-Name", required = false)
                                         String operatorName,
                                         @RequestHeader(value = "Authorization", required = false)
                                         String authorization) {
        if (request.getPanelId() == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "看板ID不能为空");
        }
        Long panelId = request.getPanelId();
        String operator = operator(operatorName, username);
        log.info("[PanelController#getOrCreateLink] POST /api/bi/panel/link, panelId={}, operator={}",
                panelId, operator);
        panelService.assureWriteAccess(panelId, operator);
        Long parsedUserId = requireAuthenticatedUserId(userId);
        Map<String, Object> context = dataWarehouseClient.getUserContext(parsedUserId.toString(), authorization);
        Object deptValue = context.get("deptId");
        Long deptId = null;
        if (deptValue != null) {
            deptId = Long.valueOf(String.valueOf(deptValue));
        }
        @SuppressWarnings("unchecked")
        List<String> deptIds;
        if (context.get("deptIds") instanceof List<?> ids) {
            deptIds = ids.stream().map(String::valueOf).toList();
        } else {
            deptIds = List.of();
        }
        String resolvedUsername;
        if (context.get("username") == null) {
            resolvedUsername = username;
        } else {
            resolvedUsername = String.valueOf(context.get("username"));
        }
        return Result.success(linkService.getOrCreate(panelId, request, parsedUserId.toString(),
                resolvedUsername, deptId, deptIds, operator));
    }
    /**
     * 查询大屏公开链接。URL去ID：GET /link?panelId= → POST body {panelId}，读端点改子路径 /link/query。
     * 链接信息含免登录 token，仅大屏创建者或 admin 可读。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 公开链接信息
     */
    @Operation(summary = "查询大屏公开链接")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏公开链接")
    // by [GLM] CHB P0-1 IDOR：链接信息含免登录 token（等同发布凭证），
    // 仅大屏创建者或 admin 可读，防止越权枚举他人大屏的公开访问地址。
    /**
    * 对链接 执行获取 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/link/query")
    public Result<LinkVO> getLink(@Valid @RequestBody PanelIdSo so,
                                  @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                  @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#getLink] POST /api/bi/panel/link/query, panelId={}", so.getPanelId());
        panelService.assureWriteAccess(so.getPanelId(), operator(operatorName, username));
        return Result.success(linkService.getByPanelId(so.getPanelId()));
    }
    /**
     * 公开查看大屏（免登录）。SEC-017：链接密码走 POST body {linkId, pwd}，不进 URL/访问日志；
     * 链接有效性/BCrypt 密码/有效期/失败限流逻辑不变。
     *
     * @param request 查看请求（linkId、pwd）
     * @return 公开链接对应的大屏详情
     */
    @Operation(summary = "公开查看大屏(免登录)")
    @OperationLog(module = "数据大屏", operation = "查看", description = "公开查看大屏")
    @PostMapping("/view")
    public Result<PanelVO> viewByLink(@RequestBody PanelViewRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "链接ID不能为空");
        }
        log.info("[PanelController#viewByLink] POST /api/bi/panel/view, linkId={}", request.getLinkId());
        return Result.success(linkService.viewByLinkId(request.getLinkId(), request.getPwd()));
    }
    /**
     * 通过有效公开链接查询其看板图表数据（免登录）。SEC-017：GET query 迁入 POST body。
     *
     * @param request 查询请求（linkId、chartId、pwd、customFilter）
     * @return 图表查询结果
     */
    @Operation(summary = "通过有效公开链接查询其看板图表数据")
    @OperationLog(module = "数据大屏", operation = "查询", description = "按公开链接范围查询图表数据")
    @PostMapping("/view/chart-data")
    public Result<Map<String, Object>> linkedChartData(@RequestBody PanelViewChartRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "链接ID不能为空");
        }
        if (request.getChartId() == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "图表ID不能为空");
        }
        String linkId = request.getLinkId();
        Long chartId = request.getChartId();
        PanelVO linkedPanel = linkService.viewByLinkId(linkId, request.getPwd());
        ChartVO chart = findChartById(linkedPanel, chartId);
        if (chart == null) {
            throw new BusinessException(HTTP_FORBIDDEN, "图表不属于该公开链接看板");
        }
        Map<String, Object> emptyIfUnbound = emptyResultIfDatasetUnbound(chart);
        if (emptyIfUnbound != null) {
            return Result.success(emptyIfUnbound);
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        if (request.getCustomFilter() != null && !request.getCustomFilter().isBlank()) {
            query.put(KEY_CUSTOM_FILTER, request.getCustomFilter());
        }
        Map<String, Object> userContext = linkService.getContextSnapshot(linkId);
        return Result.success(dataWarehouseClient.getChartDataWithUserContext(query, userContext));
    }
    /**
     * 公开链接看板的过滤组件定义（免登录）。链接有效性/密码校验复用 viewByLinkId；
     * 仅暴露过滤定义本身，不含看板数据。
     *
     * @param request 查询请求（linkId、pwd）
     * @return 过滤组件定义列表
     */
    @Operation(summary = "通过有效公开链接查询其看板过滤组件")
    @OperationLog(module = "数据大屏", operation = "查询", description = "按公开链接查询过滤组件定义")
    @PostMapping("/view/filters")
    public Result<List<FilterVO>> linkedPanelFilters(@RequestBody PanelViewRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "链接ID不能为空");
        }
        log.info("[PanelController#linkedPanelFilters] POST /api/bi/panel/view/filters, linkId={}",
                request.getLinkId());
        PanelVO linkedPanel = linkService.viewByLinkId(request.getLinkId(), request.getPwd());
        return Result.success(filterService.listByPanelId(linkedPanel.getId()));
    }
    /**
     * 公开链接看板图表下钻查询：body 覆盖 xAxis/customFilter/resultCount，链接有效性/密码/图表归属校验同 linkedChartData。
     * SEC-017：pwd 由 body 字段承载并从透传 map 剥离，避免密码进入下游取数请求。
     *
     * @param drillRequest 下钻请求体（linkId、chartId、pwd、xAxis/customFilter/resultCount）
     * @return 图表下钻查询结果
     */
    @OperationLog(module = "数据分析", operation = "下钻", description = "联动图表数据下钻")
    @PostMapping("/view/chart-data/drill")
    public Result<Map<String, Object>> linkedChartDrill(@RequestBody Map<String, Object> drillRequest) {
        // Sonar S2259：drillRequest 可能为 null（@RequestBody 反序列化空体时），统一空 Map 兜底，
        // 后续 remove/requireBodyString/parseRequiredId 不再需要逐点判空
        Map<String, Object> body;
        if (drillRequest == null) {
            body = new HashMap<>();
        } else {
            body = drillRequest;
        }
        Object pwdValue = body.remove("pwd");
        String pwd = null;
        if (pwdValue != null) {
            pwd = String.valueOf(pwdValue);
        }
        String linkId = requireBodyString(body.remove("linkId"), "链接ID");
        Long chartId = parseRequiredId(body.remove("chartId"), "图表ID");
        PanelVO linkedPanel = linkService.viewByLinkId(linkId, pwd);
        ChartVO chart = findChartById(linkedPanel, chartId);
        if (chart == null) {
            throw new BusinessException(HTTP_FORBIDDEN, "图表不属于该公开链接看板");
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        Map<String, Object> userContext = linkService.getContextSnapshot(linkId);
        if (body.get(KEY_X_AXIS) != null) {
            query.put(KEY_X_AXIS, body.get(KEY_X_AXIS));
        }
        if (body.get(KEY_CUSTOM_FILTER) != null) {
            query.put(KEY_CUSTOM_FILTER, body.get(KEY_CUSTOM_FILTER));
        }
        if (body.get(KEY_RESULT_COUNT) != null) {
            query.put(KEY_RESULT_COUNT, body.get(KEY_RESULT_COUNT));
        }
        return Result.success(dataWarehouseClient.getChartDataWithUserContext(query, userContext));
    }
    // ── 分享 ──
    /**
     * 查询大屏分享列表。URL去ID：GET /share?panelId= → POST body {panelId}，读端点改子路径 /share/list。
     * 分享配置属创建者管理信息，读前先做大屏写权限校验。
     *
     * @param so           请求体（大屏 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 分享列表
     */
    @Operation(summary = "查询大屏分享列表")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏分享列表")
    // by [GLM] CHB COD-AUTH（COD-GEN-11）：分享配置属创建者管理信息，
    // 读列表前先做大屏写权限校验（assureWriteAccess，与 POST /share 同口径），防越权枚举他人面板的授权对象
    /**
    * 对Shares 执行列出 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/share/list")
    public Result<List<ShareVO>> listShares(@Valid @RequestBody PanelIdSo so,
                                            @RequestHeader(value = "X-Operator-Name", required = false)
                                            String operatorName,
                                            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#listShares] POST /api/bi/panel/share/list, panelId={}", so.getPanelId());
        panelService.assureWriteAccess(so.getPanelId(), operator(operatorName, username));
        return Result.success(shareService.listByPanelId(so.getPanelId()));
    }
    /**
     * 分享大屏（会改写大屏可见授权，服务层先做所有权校验）。
     *
     * @param request      分享请求（panelId 等）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "分享大屏")
    @OperationLog(module = "数据大屏", operation = "分享", description = "分享数据大屏")
    // by [GLM] CHB P0-4 IDOR：分享会改写大屏可见授权，服务层先做所有权校验。
    /**
    * 处理分享。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/share")
    public Result<Void> share(@RequestBody ShareRequest request,
                              @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                              @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#share] POST /api/bi/panel/share, panelId={}", request.getPanelId());
        shareService.share(request, operator(operatorName, username));
        return Result.success();
    }
    /**
     * 取消分享（服务层先反查分享记录所属大屏并做所有权校验）。
     *
     * @param so           请求体（分享 ID）
     * @param operatorName 网关注入的操作人名（可空）
     * @param username     操作人名兜底（可空）
     * @return 操作结果
     */
    @Operation(summary = "取消分享")
    @OperationLog(module = "数据大屏", operation = "取消分享", description = "取消分享数据大屏")
    // by [GLM] CHB P0-4 IDOR：服务层先反查分享记录所属大屏并做所有权校验。
    /**
    * 处理unshare。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/share/delete")
    public Result<Void> unshare(@Valid @RequestBody IdSo so,
                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#unshare] POST /api/bi/panel/share/delete, id={}", so.getId());
        shareService.unshare(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
     * 按数据集查询引用大屏（服务间调用入口，供 data-warehouse 引用关系/删除拦截使用）。
     * 不校验用户身份：仅服务内网调用，只返回 id/name/status。
     *
     * @param so 请求体（数据集 ID）
     * @return 引用该数据集的大屏摘要列表
     */
    // by CHB
/**
 * 处理refs按数据集。
 */
    @Operation(summary = "按数据集查询引用大屏")
    @PostMapping("/refs/by-dataset")
    public Result<List<Map<String, Object>>> refsByDataset(@Valid @RequestBody DatasetIdSo so) {
        log.info("[PanelController#refsByDataset] POST /api/bi/panel/refs/by-dataset, datasetId={}", so.getDatasetId());
        return Result.success(panelService.listRefPanelsByDataset(so.getDatasetId()));
    }
}
