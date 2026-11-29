// by [GLM] CHB URL去ID：GET /list（panelId）翻转为 POST + JSON body（契约 .deploy26/CONTRACT-URL-DEID.md）
// by [GLM] CHB COD-AUTH 读路径 IDOR 收口：/list 补大屏写权限校验（COD-GEN-11）
package com.aidemo.api.bi.controller;
import com.aidemo.api.bi.service.FilterService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.FilterSaveRequest;
import com.aidemo.api.bi.vo.FilterVO;
import com.aidemo.api.bi.vo.IdSo;
import com.aidemo.api.bi.vo.PanelIdSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
/**
 * FilterController：REST 控制器。
 */
@Slf4j
@Tag(name = "过滤组件管理", description = "大屏过滤组件CRUD")
@RestController
@RequestMapping("/api/bi/filter")
@RequiredArgsConstructor
public class FilterController {
    private final FilterService filterService;
    // by [GLM] CHB COD-AUTH：/list 读路径写权限校验依赖
    private final PanelService panelService;
    /**
     * 获取大屏下所有过滤组件。// by [GLM] CHB URL去ID：GET panelId → POST body PanelIdSo
     * // by [GLM] CHB COD-AUTH（COD-GEN-11）：过滤组件是大屏编辑配置，
     * 读口径取写权限（assureWriteAccess，与 /filter/save 同口径），防越权读他人大屏的组件配置；
     * 公开链接查看页不走本端点（PanelController#/view/filters 直调 filterService，经链接密码校验）。
     */
    @Operation(summary = "获取大屏下所有过滤组件")
    @OperationLog(module = "数据大屏", operation = "查询", description = "查询大屏过滤组件")
    @PostMapping("/list")
    public Result<List<FilterVO>> listByPanelId(@Valid @RequestBody PanelIdSo so,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[FilterController#listByPanelId] POST /api/bi/filter/list, panelId={}", so.getPanelId());
        panelService.assureWriteAccess(so.getPanelId(), operator(operatorName, username));
        return Result.success(filterService.listByPanelId(so.getPanelId()));
    }
    @Operation(summary = "保存过滤组件")
    @OperationLog(module = "数据大屏", operation = "保存", description = "保存过滤组件")
    // by [GLM] CHB 等保遗留 #6：保存属写操作，服务层先校验目标大屏写权限
    // （创建者本人/admin），操作人取网关注入头（X-Operator-Name 兜底 X-Username）。
    /**
    * 对目标数据 执行保存 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/save")
    public Result<Long> save(@RequestBody FilterSaveRequest request,
                             @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                             @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[FilterController#save] POST /api/bi/filter/save, panelId={}, label={}",
                request.getPanelId(), request.getLabel());
        return Result.success(filterService.save(request.getPanelId(), request, operator(operatorName, username)));
    }
    @Operation(summary = "删除过滤组件")
    @OperationLog(module = "数据大屏", operation = "删除", description = "删除过滤组件")
    // by [GLM] CHB P0-4 IDOR：删除前在服务层反查组件所属大屏并做所有权校验。
    /**
    * 对目标数据 执行删除 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo request,
                               @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                               @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[FilterController#delete] POST /api/bi/filter/delete, id={}", request.getId());
        filterService.delete(request.getId(), operator(operatorName, username));
        return Result.success();
    }
    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于大屏衍生资源所有权校验 // by [GLM] CHB */
    private static String operator(String operatorName, String username) {
        if (operatorName != null && !operatorName.isBlank()) {
            return operatorName;
        }
        return username;
    }
}
