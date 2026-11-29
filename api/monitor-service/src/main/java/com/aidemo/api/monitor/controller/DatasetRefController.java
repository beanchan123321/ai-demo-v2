//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /by-dataset（datasetId）翻转为 POST + JSON body DatasetIdRequest
// （data-warehouse 的 MonitorRefClient 已同批锁步翻转；api_path /api/monitor 裸路径，零种子改动）
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.DatasetIdRequest;
import com.aidemo.api.monitor.mapper.DatasetRefMapper;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.aidemo.common.annotation.OperationLog;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 数据集引用查询（服务间调用入口）。
 *
 * <p>数据集删除前的引用校验需要汇总监控侧占用情况：监控规则与 AI 报告任务。
 * 该接口只返回 id/name/status，不含业务明细，供 data-warehouse 内网调用。</p>
 *
 * //@AI-GEN:2026-10-22 [NEW] by CHB
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc / S103 长行拆分
@Slf4j
@Tag(name = "数据集引用查询", description = "供数据仓库查询数据集被监控规则/AI 报告任务引用情况")
@RestController
@RequestMapping("/api/monitor/refs")
@RequiredArgsConstructor
public class DatasetRefController {

    private final DatasetRefMapper datasetRefMapper;

    /**
     * 按数据集查询监控侧引用列表（监控规则 + AI 报告任务占用）
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdRequest
     *
     * @param request 含数据集 ID 的请求体
     * @return 引用列表（id/name/status）
     */
    @Operation(summary = "按数据集查询监控侧引用")
    @PostMapping("/by-dataset")
    @OperationLog(module = "智能监控告警", operation = "查询数据集监控引用")
    public Result<List<Map<String, Object>>> refsByDataset(@Valid @RequestBody DatasetIdRequest request) {
        log.info("[DatasetRefController#refsByDataset] POST /api/monitor/refs/by-dataset, datasetId={}",
                request.getDatasetId());
        return Result.success(datasetRefMapper.selectRefsByDataset(request.getDatasetId()));
    }
}
