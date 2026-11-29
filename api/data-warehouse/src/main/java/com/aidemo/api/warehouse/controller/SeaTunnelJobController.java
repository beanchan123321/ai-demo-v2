// by [GLM] CHB
// by [GLM] CHB URL去ID：GET /jobs/detail（jobId 属 ID 类参数）翻转为 POST + body SeaTunnelJobIdSo；
// /jobs（pageNum/pageSize/keyword/status）无 ID 类参数保持 GET（契约豁免）
package com.aidemo.api.warehouse.controller;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import com.aidemo.api.warehouse.service.SeaTunnelJobService;
import com.aidemo.api.warehouse.vo.SeaTunnelJobIdSo;
import com.aidemo.api.warehouse.vo.SeaTunnelJobRestartVO;
import com.aidemo.api.warehouse.vo.SeaTunnelJobVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
@Slf4j
@Tag(name = "SeaTunnel 作业管理")
@RestController
@RequestMapping("/api/warehouse/seatunnel")
@RequiredArgsConstructor
public class SeaTunnelJobController {
    private final SeaTunnelJobService seaTunnelJobService;
    /** 作业列表。豁免：pageNum/pageSize/keyword/status 均非 ID 类参数，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    @Operation(summary = "作业列表")
    @GetMapping("/jobs")
    public Result<PageResult<SeaTunnelJobVO>> listJobs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) {
        log.info("[listJobs] 查询 SeaTunnel 作业列表, page={}/{}, keyword={}, status={}",
                pageNum, pageSize, keyword, status);
        return Result.success(seaTunnelJobService.page(pageNum, pageSize, keyword, status));
    }
    /** 作业详情。// by [GLM] CHB URL去ID：GET jobId → POST body SeaTunnelJobIdSo（既有 DTO 复用） */
    @Operation(summary = "作业详情")
    @PostMapping("/jobs/detail")
    public Result<SeaTunnelJobVO> getJob(@Valid @RequestBody SeaTunnelJobIdSo so) {
        log.info("[getJob] 查询 SeaTunnel 作业详情, jobId={}", so.getJobId());
        return Result.success(seaTunnelJobService.getByJobId(so.getJobId()));
    }
    @Operation(summary = "停止作业")
    @OperationLog(module = "SeaTunnel任务", operation = "停止", description = "停止 SeaTunnel 同步任务")
    @PostMapping("/jobs/stop")
    public Result<Void> stopJob(@RequestBody SeaTunnelJobIdSo so) {
        log.info("[stopJob] 停止 SeaTunnel 作业, jobId={}", so.getJobId());
        seaTunnelJobService.stopJob(so.getJobId());
        return Result.success();
    }
    /** 重启作业：jobId 属 ID 类参数走 body（URL去ID 契约）；权限沿用模块前缀 /api/warehouse/seatunnel（sys_permission 1255）。
     * 返回新作业去向（旧作业/新作业 ID + 新作业即时状态），前端据此给可验证的完成反馈（UXP-11） // by [GLM] CHB */
    @Operation(summary = "重启作业")
    @OperationLog(module = "SeaTunnel任务", operation = "重启", description = "重启 SeaTunnel 同步任务")
    @PostMapping("/jobs/restart")
    public Result<SeaTunnelJobRestartVO> restartJob(@Valid @RequestBody SeaTunnelJobIdSo so) {
        log.info("[restartJob] 重启 SeaTunnel 作业, jobId={}", so.getJobId());
        return Result.success(seaTunnelJobService.restartJob(so.getJobId()));
    }
}
