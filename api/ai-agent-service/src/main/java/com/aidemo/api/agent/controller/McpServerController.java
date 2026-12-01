package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiMcpServer;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "MCP工具源", operation = "MCP Server 管理")
@RestController
@RequestMapping("/api/agent/mcp-servers")
@RequiredArgsConstructor
public class McpServerController {

    private final McpSyncService mcpSyncService;

    public record McpQueryReq(String keyword) {}

    @OperationLog(module = "MCP工具源", operation = "查询MCP Server列表", description = "查询当前租户已注册的标准MCP Server（凭据脱敏）")
    @PostMapping("/list")
    public Result<List<AiMcpServer>> list(@RequestBody(required = false) McpQueryReq req) {
        return Result.success(mcpSyncService.list(req != null ? req.keyword() : null));
    }

    @OperationLog(module = "MCP工具源", operation = "保存MCP Server", description = "注册或更新标准MCP Server配置并加密存储鉴权头")
    @PostMapping("/save")
    public Result<AiMcpServer> save(@Valid @RequestBody McpSyncService.McpServerReq req) {
        return Result.success(mcpSyncService.save(req));
    }

    @OperationLog(module = "MCP工具源", operation = "同步MCP工具", description = "向MCP Server拉取tools/list并入库（默认禁用且为WRITE级别）")
    @PostMapping("/{id}/sync-tools")
    public Result<List<AiToolRegistry>> syncTools(@PathVariable long id) {
        return Result.success(mcpSyncService.syncTools(id));
    }

    @OperationLog(module = "MCP工具源", operation = "删除MCP Server", description = "删除指定的MCP Server配置")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody AgentDtos.IdReq req) {
        mcpSyncService.delete(req.id());
        return Result.success();
    }
}
