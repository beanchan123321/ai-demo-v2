package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService;
import com.aidemo.api.agent.service.ToolRegistryService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "平台工具注册", operation = "工具注册表管理")
@RestController
@RequestMapping("/api/agent/tools")
@RequiredArgsConstructor
public class ToolRegistryController {

    private final ToolRegistryService toolService;
    private final ToolGovernanceConsistencyService governanceService;

    @OperationLog(module = "平台工具注册", operation = "查询平台工具", description = "查询已注册的跨服务Tool列表与风险等级")
    @PostMapping("/list")
    public Result<List<AiToolRegistry>> list(@RequestBody(required = false) AgentDtos.ToolQueryReq req) {
        return Result.success(toolService.list(req));
    }

    @OperationLog(module = "平台工具注册", operation = "启停平台工具", description = "启用或停用指定平台工具")
    @PostMapping("/toggle")
    public Result<Void> toggle(@Valid @RequestBody AgentDtos.ToggleReq req) {
        toolService.toggle(req.id(), req.enabled());
        return Result.success();
    }

    @OperationLog(module = "平台工具注册", operation = "保存平台工具", description = "新增或编辑受控 REST 平台工具")
    @PostMapping("/save")
    public Result<AiToolRegistry> save(@Valid @RequestBody AgentDtos.ToolSaveReq req) {
        return Result.success(toolService.save(req));
    }

    @OperationLog(module = "平台工具注册", operation = "治理一致性报告",
            description = "比对工具注册表与本体动作的风险等级、权限码与注册行")
    @PostMapping("/governance-report")
    public Result<ToolGovernanceConsistencyService.GovernanceReport> governanceReport() {
        return Result.success(governanceService.report(TenantContext.require()));
    }

    @OperationLog(module = "平台工具注册", operation = "治理元数据对齐",
            description = "以本体动作目录为准对齐工具注册行的风险等级与权限码，缺失行补停用占位")
    @PostMapping("/governance-align")
    public Result<ToolGovernanceConsistencyService.AlignResult> governanceAlign() {
        return Result.success(governanceService.align(TenantContext.require()));
    }
}
