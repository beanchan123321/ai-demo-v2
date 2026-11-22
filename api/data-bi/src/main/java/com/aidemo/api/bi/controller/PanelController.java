//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068/S1192：删除未用注入字段 chartService；重复字面量提取常量
//@AI-GEN:2026-10-22 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH 读路径 IDOR 收口：/share/list 补大屏写权限校验
//（分享配置属创建者管理）、/home-scope/list 操作人必填且按大屏创建者隔离回传、detail 草稿校验收编至 service
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：含 ID 类参数的 GET（detail、published、published/chart-data、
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
import com.aidemo.api.bi.vo.*;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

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

@Slf4j
@Tag(name = "大屏管理", description = "数据大屏CRUD与发布管理")
@RestController
@RequestMapping("/api/bi/panel")
@RequiredArgsConstructor
public class PanelController {
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：重复字面量提取常量（图表配置键名）
    private static final String KEY_CUSTOM_FILTER = "customFilter";
    private static final String KEY_X_AXIS = "xAxis";
    private static final String KEY_RESULT_COUNT = "resultCount";


    private final PanelService panelService;
    private final ObjectMapper objectMapper;
    private final LinkService linkService;
    private final ShareService shareService;
    private final FilterService filterService;
    private final DataWarehouseClient dataWarehouseClient;

    /** 大屏目录树。豁免：keyword 非 ID 类参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "大屏目录树")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏目录树")
    //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 目录树按操作人可见性过滤：草稿仅创建者可见、已发布按发布范围；
    // 节点回传 canEdit 供前端隐藏写操作入口。无身份头时按未登录口径 fail-closed（仅 ALL 范围发布看板可见）。
    @GetMapping("/tree")
    public Result<List<PanelVO>> tree(@RequestParam(required = false) String keyword,
                                      @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                      @RequestHeader(value = "X-Username", required = false) String username,
                                      @RequestHeader(value = "X-User-Id", required = false) String userId) {
        log.info("[PanelController#tree] GET /api/bi/panel/tree, keyword={}", keyword);
        return Result.success(panelService.tree(keyword, operator(operatorName, username), parseUserIdOrNull(userId)));
    }

    /** X-User-Id 解析失败按 null 处理（目录树读接口，发布范围 EXISTS 自然不命中） //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB */
    private Long parseUserIdOrNull(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(userId);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 大屏详情。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "大屏详情")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏详情")
    //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 草稿读私有（非创建者读他人草稿 403，封编辑器 URL 直达）+ 回传 canEdit
    //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：草稿读私有校验收编至 PanelService#getById（服务层强制，
    // 发布范围校验仍在控制器先做），operator 继续用于 canEdit 标注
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

    /** 当前用户可查看的已发布看板。豁免：仅 X-User-Id 头，无 URL ID 参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "当前用户可查看的已发布看板")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询当前用户获准的发布大屏")
    @GetMapping("/my-published")
    public Result<List<PanelVO>> myPublished(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.listPublishedForUser(requireAuthenticatedUserId(userId)));
    }

    /** 按当前用户授权查看已发布看板。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "按当前用户授权查看已发布看板")
    @OperationLog(module = "数据大屏", operation = "查看", description = "按授权查看发布大屏")
    @PostMapping("/published")
    public Result<PanelVO> publishedById(@Valid @RequestBody IdSo so,
                                         @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.getPublishedForUser(so.getId(), requireAuthenticatedUserId(userId)));
    }

    private Long requireAuthenticatedUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        try {
            long parsed = Long.parseLong(userId);
            if (parsed <= 0) throw new NumberFormatException("user id must be positive");
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "用户身份无效");
        }
    }

    /**
     * 【等保2.0】取网关注入的操作人名（X-Operator-Name，兜底 X-Username），
     * 用于大屏写操作的所有权校验与 create_by/update_by 记录。头由网关剥离重写，客户端无法伪造。
     */
    private String operator(String operatorName, String username) {
        return operatorName != null && !operatorName.isBlank() ? operatorName : username;
    }

    /** 按当前用户授权获取已发布看板图表数据。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET panelId+chartId+customFilter → POST body PublishedChartQuerySo */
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
        String customFilter = so.getCustomFilter();
        panelService.ensurePublishedAccess(panelId, requireAuthenticatedUserId(userId));
        // 草稿/发布分离：读发布冻结的图表配置（历史发布无冻结内容时回退实时行） //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR
        ChartVO chart = panelService.getPublishedChartVO(panelId, chartId);
        if (chart == null) {
            throw new BusinessException(403, "图表不属于该看板或未发布");
        }
        Map<String, Object> emptyIfUnbound = emptyResultIfDatasetUnbound(chart);
        if (emptyIfUnbound != null) {
            return Result.success(emptyIfUnbound);
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        if (customFilter != null && !customFilter.isBlank()) {
            query.put(KEY_CUSTOM_FILTER, customFilter);
        }
        // 带用户身份取数：SQL 数据集系统参数注入需要用户上下文（匿名会被 warehouse 拒绝）
        // //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题31：原匿名调用）
        return Result.success(dataWarehouseClient.getChartData(query, userId, operator(operatorName, username)));
    }

    /**
     * 发布大屏图表下钻查询：body 覆盖 xAxis/customFilter（下钻语义在 ViewPanel 前端构建），
     * 鉴权与图表归属校验同 publishedChartData。 //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
     */
    @OperationLog(module = "数据分析", operation = "下钻", description = "发布态图表数据下钻")
    @PostMapping("/published/chart-data/drill")
    public Result<Map<String, Object>> publishedChartDrill(
            @RequestBody Map<String, Object> drillRequest,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName) {
        Long panelId = parseRequiredId(drillRequest.remove("panelId"), "看板ID");
        Long chartId = parseRequiredId(drillRequest.remove("chartId"), "图表ID");
        panelService.ensurePublishedAccess(panelId, requireAuthenticatedUserId(userId));
        // 草稿/发布分离：读发布冻结的图表配置（历史发布无冻结内容时回退实时行） //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR
        ChartVO chart = panelService.getPublishedChartVO(panelId, chartId);
        if (chart == null) {
            throw new BusinessException(403, "图表不属于该看板或未发布");
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        if (drillRequest.get(KEY_X_AXIS) != null) query.put(KEY_X_AXIS, drillRequest.get(KEY_X_AXIS));
        if (drillRequest.get(KEY_CUSTOM_FILTER) != null) query.put(KEY_CUSTOM_FILTER, drillRequest.get(KEY_CUSTOM_FILTER));
        if (drillRequest.get(KEY_RESULT_COUNT) != null) query.put(KEY_RESULT_COUNT, drillRequest.get(KEY_RESULT_COUNT));
        // 带用户身份取数：SQL 数据集系统参数注入需要用户上下文 //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题31：原 userId 传 null）
        return Result.success(dataWarehouseClient.getChartData(query, userId, operatorName));
    }

    /**
     * 未绑定数据集的图表（编辑器中新建尚未配置数据源）：返回空数据集结果而非报错，
     * 避免查看页因单个未配置图表整体加载失败。返回 null 表示已绑定，可正常查询。
     */
    private Map<String, Object> emptyResultIfDatasetUnbound(ChartVO chart) {
        if (chart.getTableId() != null) {
            return null;
        }
        Map<String, Object> empty = new HashMap<>();
        empty.put("fields", List.of());
        empty.put("data", List.of());
        empty.put("total", 0);
        return empty;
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
        // //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44：发布/链接查看页原不传 params，editor 级参数直接被拒）
        Map<String, String> sqlParams = parseSqlParams(chart.getCustomAttr());
        if (!sqlParams.isEmpty()) {
            query.put("params", sqlParams);
        }
        return query;
    }

    /**
     * 解析图表 customAttr JSON 中的 sqlParams 数组（[{name,value}]）→ Map；
     * customAttr 缺失/非 JSON/无 sqlParams 时返回空 Map（不参与注入）。
     * //@AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44：发布/链接查看页 SQL 数据集参数透传）
     */
    private Map<String, String> parseSqlParams(String customAttr) {
        if (customAttr == null || customAttr.isBlank()) {
            return Map.of();
        }
        try {
            com.fasterxml.jackson.databind.JsonNode arr = objectMapper.readTree(customAttr).path("sqlParams");
            if (!arr.isArray() || arr.isEmpty()) {
                return Map.of();
            }
            Map<String, String> params = new HashMap<>();
            for (com.fasterxml.jackson.databind.JsonNode item : arr) {
                String name = item.path("name").asText("");
                if (!name.isBlank()) {
                    params.put(name, item.path("value").asText(""));
                }
            }
            return params;
        } catch (Exception e) {
            log.warn("[buildChartDataQuery] 解析 customAttr.sqlParams 失败，忽略参数透传: {}", e.getMessage());
            return Map.of();
        }
    }

    /**
     * 从请求体读取必填主键：POST 接口原路径参数改由 body 承载后的统一校验。
     */
    private Long parseRequiredId(Object value, String label) {
        if (value == null || String.valueOf(value).isBlank()) {
            throw new BusinessException(400, label + "不能为空");
        }
        try {
            long parsed = value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
            if (parsed <= 0) {
                throw new NumberFormatException("id must be positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(400, label + "格式无效");
        }
    }

    /**
     * 从请求体读取必填字符串参数（如公开链接 linkId）。
     */
    private String requireBodyString(Object value, String label) {
        String text = value == null ? null : String.valueOf(value);
        if (text == null || text.isBlank()) {
            throw new BusinessException(400, label + "不能为空");
        }
        return text;
    }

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

    @Operation(summary = "更新大屏")
    @OperationLog(module = "数据大屏", operation = "编辑", description = "更新数据大屏")
    @PostMapping("/update")
    public Result<Void> update(@RequestBody PanelRequest request,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getId() == null) {
            throw new BusinessException(400, "看板ID不能为空");
        }
        log.info("[PanelController#update] POST /api/bi/panel/update, id={}", request.getId());
        panelService.update(request.getId(), request, operator(operatorName, username));
        return Result.success();
    }

    /**
     * 轻量改名（body: {id, name}）：只更新名称与审计字段，跳过 update 的画布大字段重写；
     * 服务层先做所有权校验（assureWriteAccess，与 update 同口径，即本模块按钮级二次校验风格），
     * 名称冲突校验保留。 //@AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题16）
     */
    @Operation(summary = "重命名驾驶舱")
    @OperationLog(module = "数据大屏", operation = "编辑", description = "重命名驾驶舱")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题16）：目录树内联改名走专用轻量端点，避免全量 update 携带画布大字段
    @PostMapping("/rename")
    public Result<Void> rename(@RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        Long id = parseRequiredId(body == null ? null : body.get("id"), "看板ID");
        String name = requireBodyString(body == null ? null : body.get("name"), "驾驶舱名称");
        log.info("[PanelController#rename] POST /api/bi/panel/rename, id={}", id);
        panelService.renamePanel(id, name, operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "设为系统首页驾驶舱")
    @OperationLog(module = "数据大屏", operation = "设为首页", description = "设置系统首页驾驶舱")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：全局首页影响所有用户，语义等同 publish，
    // 服务层先做大屏所有权校验（创建者本人/admin），操作人取网关注入头。
    @PostMapping("/set-home")
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    public Result<Void> setHome(@RequestBody IdSo so,
                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#setHome] POST /api/bi/panel/set-home, id={}", so.getId());
        panelService.setHomePanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    @OperationLog(module = "驾驶舱管理", operation = "设为默认驾驶舱", description = "设置系统内置默认驾驶舱")
    @Operation(summary = "设为默认驾驶舱")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：改全局默认驾驶舱语义等同 publish，服务层先校验所有权。
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    @PostMapping("/set-default")
    public Result<Void> setDefaultPanel(@RequestBody IdSo so,
                                        @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                        @RequestHeader(value = "X-Username", required = false) String username) {
        panelService.setDefaultPanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    @OperationLog(module = "驾驶舱管理", operation = "取消默认驾驶舱", description = "取消系统内置默认驾驶舱")
    @Operation(summary = "取消默认驾驶舱")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：同 set-default，服务层先校验所有权。
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    @PostMapping("/unset-default")
    public Result<Void> unsetDefaultPanel(@Valid @RequestBody IdSo so,
                                          @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                          @RequestHeader(value = "X-Username", required = false) String username) {
        panelService.unsetDefaultPanel(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    /** 查询系统首页驾驶舱。豁免：仅 X-User-Id 头，无 URL ID 参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "查询系统首页驾驶舱")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询系统首页驾驶舱")
    @GetMapping("/home")
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    public Result<PanelVO> home(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        return Result.success(panelService.getHomePanelForUser(requireAuthenticatedUserId(userId)));
    }

    /** 导出大屏为模板压缩包。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "导出大屏为模板压缩包")
    @OperationLog(module = "数据大屏", operation = "导出", description = "导出大屏模板压缩包")
    @PostMapping("/export-template")
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：导出含画布/图表完整配置，属属主操作，
    // 先做所有权校验（创建者/admin），防止越权打包他人大屏内容。
    public void exportTemplate(@Valid @RequestBody IdSo so,
                               @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                               @RequestHeader(value = "X-Username", required = false) String username,
                               HttpServletResponse response) throws IOException {
        log.info("[PanelController#exportTemplate] POST /api/bi/panel/export-template, id={}", so.getId());
        String operator = operator(operatorName, username);
        panelService.assureWriteAccess(so.getId(), operator);
        PanelVO panel = panelService.getById(so.getId(), operator);
        String fileName = URLEncoder.encode((panel.getName() == null ? "panel" : panel.getName()) + "-模板.zip", StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        PanelTemplateZipUtil.writeZip(panel, objectMapper, response.getOutputStream());
    }

    @Operation(summary = "删除大屏")
    @OperationLog(module = "数据大屏", operation = "删除", description = "删除数据大屏")
    @PostMapping("/delete")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（修复：原实现只打日志直接返回，未执行删除）
    public Result<Void> delete(@Valid @RequestBody IdSo so,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#delete] POST /api/bi/panel/delete, id={}", so.getId());
        panelService.delete(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "按作用域设置首页驾驶舱（全局/角色组/个人）")
    @OperationLog(module = "数据大屏", operation = "设为首页", description = "按作用域设置首页驾驶舱")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：改全局/角色组/他人个人首页语义等同 publish，
    // 服务层先做大屏所有权校验；USER 作用域绑本人（自助）免校验。
    @PostMapping("/home-scope")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 补 @Valid 使 HomeScopeRequest 注解校验生效（与 deleteHomeScope 对齐）
    public Result<Void> setHomeScope(@Valid @RequestBody HomeScopeRequest request,
                                     @RequestHeader(value = "X-User-Id", required = false) String userId,
                                     @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                     @RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getPanelId() == null) {
            throw new BusinessException(400, "看板ID不能为空");
        }
        log.info("[PanelController#setHomeScope] POST /api/bi/panel/home-scope, panelId={}, scopeType={}, scopeId={}",
                request.getPanelId(), request.getScopeType(), request.getScopeId());
        panelService.setHomeScope(request.getPanelId(), request, requireAuthenticatedUserId(userId), operator(operatorName, username));
        return Result.success();
    }

    /** 查询首页作用域绑定列表。豁免：无任何参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "查询首页作用域绑定列表")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询首页作用域绑定列表")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：调用方核查结论——仅角色组管理配置页 RoleGroupList.vue 使用
    //（首页渲染走 GET /home 三级解析，不读此列表），属管理配置读端点；operator 必填（缺失 401），
    // 服务层按绑定大屏的创建者隔离回传（isEditableBy），他人面板的绑定不再泄露给其他管理员。
    @GetMapping("/home-scope/list")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public Result<List<HomeScopeVO>> listHomeScopes(
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        String operator = operator(operatorName, username);
        if (operator == null || operator.isBlank()) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        return Result.success(panelService.listHomeScopes(operator));
    }

    @Operation(summary = "解除首页作用域绑定")
    @OperationLog(module = "数据大屏", operation = "解除首页", description = "解除首页作用域绑定")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：解除 ROLE_GROUP 绑定前服务层先反查
    // 绑定大屏并做所有权校验；USER 作用域保留仅本人解除。
    //@AI-GEN:2026-11-13 [FIX] by [GLM] CHB 解除接口改用 HomeScopeDeleteRequest（scopeType+scopeId），
    // 不再复用 HomeScopeRequest——其 panelId @NotNull 误伤解除接口（大屏ID不能为空）。
    @PostMapping("/home-scope/delete")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public Result<Void> deleteHomeScope(@Valid @RequestBody HomeScopeDeleteRequest request,
                                        @RequestHeader(value = "X-User-Id", required = false) String userId,
                                        @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                        @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#deleteHomeScope] POST /api/bi/panel/home-scope/delete, scopeType={}, scopeId={}",
                request.getScopeType(), request.getScopeId());
        panelService.deleteHomeScope(request.getScopeType(), request.getScopeId(), requireAuthenticatedUserId(userId), operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "发布大屏")
    @OperationLog(module = "数据大屏", operation = "发布", description = "发布数据大屏")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：发布/改授权名单等同编辑大屏，服务层先做所有权校验。
    @PostMapping("/publish")
    public Result<Void> publish(@RequestBody(required = false) PublishRequest request,
                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                @RequestHeader(value = "X-Username", required = false) String username) {
        if (request == null || request.getId() == null) {
            throw new BusinessException(400, "看板ID不能为空");
        }
        log.info("[PanelController#publish] POST /api/bi/panel/publish, id={}, scope={}", request.getId(), request.getScope());
        panelService.publish(request.getId(), request, operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "查询发布范围与授权名单")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏发布范围与授权名单")
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：发布配置（授权名单）属大屏属主信息，
    // 先做所有权校验（创建者/admin），防止越权探测他人大屏的授权对象。
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo
    @PostMapping("/publish-info")
    public Result<java.util.Map<String, Object>> publishInfo(@Valid @RequestBody IdSo so,
                                                             @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                             @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#publishInfo] POST /api/bi/panel/publish-info, id={}", so.getId());
        panelService.assureWriteAccess(so.getId(), operator(operatorName, username));
        return Result.success(panelService.getPublishInfo(so.getId()));
    }

    @Operation(summary = "取消发布")
    @OperationLog(module = "数据大屏", operation = "取消发布", description = "取消发布数据大屏")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：取消发布等同编辑大屏，服务层先做所有权校验。
    @PostMapping("/unpublish")
    public Result<Void> unpublish(@RequestBody IdSo so,
                                  @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                  @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#unpublish] POST /api/bi/panel/unpublish, id={}, operator={}", so.getId(), operator(operatorName, username));
        panelService.unpublish(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    // ── 公开链接 ──

    @Operation(summary = "获取或创建公开链接")
    @OperationLog(module = "数据大屏", operation = "创建链接", description = "获取或创建公开链接")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-1 IDOR：公开链接 token 即免登录凭证，铸造/改写等同发布操作，
    // 先校验调用者对大屏的写权限（LinkServiceImpl#getOrCreate 内还有一次服务层校验兜底）。
    @PostMapping("/link")
    public Result<LinkVO> getOrCreateLink(@RequestBody LinkRequest request,
                                         @RequestHeader(value = "X-User-Id", required = false) String userId,
                                         @RequestHeader(value = "X-Username", required = false) String username,
                                         @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                         @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (request.getPanelId() == null) {
            throw new BusinessException(400, "看板ID不能为空");
        }
        Long panelId = request.getPanelId();
        String operator = operator(operatorName, username);
        log.info("[PanelController#getOrCreateLink] POST /api/bi/panel/link, panelId={}, operator={}", panelId, operator);
        panelService.assureWriteAccess(panelId, operator);
        Long parsedUserId = requireAuthenticatedUserId(userId);
        Map<String, Object> context = dataWarehouseClient.getUserContext(parsedUserId.toString(), authorization);
        Object deptValue = context.get("deptId");
        Long deptId = deptValue == null ? null : Long.valueOf(String.valueOf(deptValue));
        @SuppressWarnings("unchecked")
        List<String> deptIds = context.get("deptIds") instanceof List<?> ids
                ? ids.stream().map(String::valueOf).toList() : List.of();
        String resolvedUsername = context.get("username") == null ? username : String.valueOf(context.get("username"));
        return Result.success(linkService.getOrCreate(panelId, request, parsedUserId.toString(), resolvedUsername, deptId, deptIds, operator));
    }

    /**
     * 查询大屏公开链接。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /link?panelId= 翻转为
     * POST body {panelId}；因既有 POST /link（铸造链接）占用同路径，读端点改子路径 /link/query，
     * 裸路径 api_path（/api/bi/panel）前缀匹配覆盖、零种子改动。
     */
    @Operation(summary = "查询大屏公开链接")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏公开链接")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-1 IDOR：链接信息含免登录 token（等同发布凭证），
    // 仅大屏创建者或 admin 可读，防止越权枚举他人大屏的公开访问地址。
    @PostMapping("/link/query")
    public Result<LinkVO> getLink(@Valid @RequestBody PanelIdSo so,
                                  @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                  @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#getLink] POST /api/bi/panel/link/query, panelId={}", so.getPanelId());
        panelService.assureWriteAccess(so.getPanelId(), operator(operatorName, username));
        return Result.success(linkService.getByPanelId(so.getPanelId()));
    }

    /**
     * 公开查看大屏（免登录）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：链接密码原走 GET query，会落入访问日志/网关审计，
     * 迁移为 POST body {linkId, pwd}；网关白名单按路径前缀匹配、与 HTTP 方法无关，仍免登录；
     * 链接有效性/BCrypt 密码/有效期/失败限流逻辑不变。
     */
    @Operation(summary = "公开查看大屏(免登录)")
    @OperationLog(module = "数据大屏", operation = "查看", description = "公开查看大屏")
    @PostMapping("/view")
    public Result<PanelVO> viewByLink(@RequestBody PanelViewRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(400, "链接ID不能为空");
        }
        log.info("[PanelController#viewByLink] POST /api/bi/panel/view, linkId={}", request.getLinkId());
        return Result.success(linkService.viewByLinkId(request.getLinkId(), request.getPwd()));
    }

    /**
     * 通过有效公开链接查询其看板图表数据（免登录）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：GET query 整体迁入 POST body {linkId, chartId, pwd, customFilter}。
     */
    @Operation(summary = "通过有效公开链接查询其看板图表数据")
    @OperationLog(module = "数据大屏", operation = "查询", description = "按公开链接范围查询图表数据")
    @PostMapping("/view/chart-data")
    public Result<Map<String, Object>> linkedChartData(@RequestBody PanelViewChartRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(400, "链接ID不能为空");
        }
        if (request.getChartId() == null) {
            throw new BusinessException(400, "图表ID不能为空");
        }
        String linkId = request.getLinkId();
        Long chartId = request.getChartId();
        PanelVO linkedPanel = linkService.viewByLinkId(linkId, request.getPwd());
        ChartVO chart = linkedPanel.getCharts() == null ? null : linkedPanel.getCharts().stream()
                .filter(item -> Objects.equals(chartId, item.getId()))
                .findFirst().orElse(null);
        if (chart == null) {
            throw new BusinessException(403, "图表不属于该公开链接看板");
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
     * 公开链接看板的过滤组件定义（免登录，走 /api/bi/panel/view 白名单前缀）。
     * 查看页据其默认值构建过滤条件，与编辑器「应用过滤」后口径一致。
     * 链接有效性/密码校验复用 viewByLinkId；仅暴露过滤定义本身，不含看板数据。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：GET query 迁入 POST body {linkId, pwd}。
     */
    @Operation(summary = "通过有效公开链接查询其看板过滤组件")
    @OperationLog(module = "数据大屏", operation = "查询", description = "按公开链接查询过滤组件定义")
    @PostMapping("/view/filters")
    public Result<List<FilterVO>> linkedPanelFilters(@RequestBody PanelViewRequest request) {
        if (request == null || request.getLinkId() == null || request.getLinkId().isBlank()) {
            throw new BusinessException(400, "链接ID不能为空");
        }
        log.info("[PanelController#linkedPanelFilters] POST /api/bi/panel/view/filters, linkId={}", request.getLinkId());
        PanelVO linkedPanel = linkService.viewByLinkId(request.getLinkId(), request.getPwd());
        return Result.success(filterService.listByPanelId(linkedPanel.getId()));
    }

    /**
     * 公开链接看板图表下钻查询：body 覆盖 xAxis/customFilter/resultCount（下钻语义在 ViewPanel 前端构建），
     * 链接有效性/密码/图表归属校验同 linkedChartData。 //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：pwd 由 query 参数迁入 body 字段 pwd，
     * 取出后即从透传 map 中剥离，避免密码进入下游取数请求。
     */
    @OperationLog(module = "数据分析", operation = "下钻", description = "联动图表数据下钻")
    @PostMapping("/view/chart-data/drill")
    public Result<Map<String, Object>> linkedChartDrill(@RequestBody Map<String, Object> drillRequest) {
        Object pwdValue = drillRequest == null ? null : drillRequest.remove("pwd");
        String pwd = pwdValue == null ? null : String.valueOf(pwdValue);
        String linkId = requireBodyString(drillRequest.remove("linkId"), "链接ID");
        Long chartId = parseRequiredId(drillRequest.remove("chartId"), "图表ID");
        PanelVO linkedPanel = linkService.viewByLinkId(linkId, pwd);
        ChartVO chart = linkedPanel.getCharts() == null ? null : linkedPanel.getCharts().stream()
                .filter(item -> Objects.equals(chartId, item.getId()))
                .findFirst().orElse(null);
        if (chart == null) {
            throw new BusinessException(403, "图表不属于该公开链接看板");
        }
        Map<String, Object> query = buildChartDataQuery(chart);
        Map<String, Object> userContext = linkService.getContextSnapshot(linkId);
        if (drillRequest.get(KEY_X_AXIS) != null) query.put(KEY_X_AXIS, drillRequest.get(KEY_X_AXIS));
        if (drillRequest.get(KEY_CUSTOM_FILTER) != null) query.put(KEY_CUSTOM_FILTER, drillRequest.get(KEY_CUSTOM_FILTER));
        if (drillRequest.get(KEY_RESULT_COUNT) != null) query.put(KEY_RESULT_COUNT, drillRequest.get(KEY_RESULT_COUNT));
        return Result.success(dataWarehouseClient.getChartDataWithUserContext(query, userContext));
    }

    // ── 分享 ──

    /**
     * 查询大屏分享列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /share?panelId= 翻转为
     * POST body {panelId}；因既有 POST /share（分享大屏）占用同路径，读端点改子路径 /share/list，
     * 裸路径 api_path（/api/bi/panel）前缀匹配覆盖、零种子改动。
     */
    @Operation(summary = "查询大屏分享列表")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏分享列表")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH（COD-GEN-11）：分享配置属创建者管理信息，
    // 读列表前先做大屏写权限校验（assureWriteAccess，与 POST /share 同口径），防越权枚举他人面板的授权对象
    @PostMapping("/share/list")
    public Result<List<ShareVO>> listShares(@Valid @RequestBody PanelIdSo so,
                                            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#listShares] POST /api/bi/panel/share/list, panelId={}", so.getPanelId());
        panelService.assureWriteAccess(so.getPanelId(), operator(operatorName, username));
        return Result.success(shareService.listByPanelId(so.getPanelId()));
    }

    @Operation(summary = "分享大屏")
    @OperationLog(module = "数据大屏", operation = "分享", description = "分享数据大屏")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：分享会改写大屏可见授权，服务层先做所有权校验。
    @PostMapping("/share")
    public Result<Void> share(@RequestBody ShareRequest request,
                              @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                              @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PanelController#share] POST /api/bi/panel/share, panelId={}", request.getPanelId());
        shareService.share(request, operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "取消分享")
    @OperationLog(module = "数据大屏", operation = "取消分享", description = "取消分享数据大屏")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：服务层先反查分享记录所属大屏并做所有权校验。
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
     * 不校验用户身份：仅服务内网调用，不对外暴露敏感数据，只返回 id/name/status。
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo
     * （data-warehouse DataBiClient 已同步翻转，Wave A 同批）。
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    @Operation(summary = "按数据集查询引用大屏")
    @PostMapping("/refs/by-dataset")
    public Result<List<Map<String, Object>>> refsByDataset(@Valid @RequestBody DatasetIdSo so) {
        log.info("[PanelController#refsByDataset] POST /api/bi/panel/refs/by-dataset, datasetId={}", so.getDatasetId());
        return Result.success(panelService.listRefPanelsByDataset(so.getDatasetId()));
    }
}
