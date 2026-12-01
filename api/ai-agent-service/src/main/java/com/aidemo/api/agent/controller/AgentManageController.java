package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDetailVO;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.AgentSaveReq;
import com.aidemo.api.agent.service.AgentManageService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "智能体管理", operation = "智能体配置")
@RestController
@RequestMapping("/api/agent/agents")
@RequiredArgsConstructor
public class AgentManageController {

    private final AgentManageService agentService;

    @OperationLog(module = "智能体管理", operation = "查询智能体列表", description = "查询当前租户下的智能体配置列表")
    @PostMapping("/list")
    public Result<List<AgentDetailVO>> list(@RequestBody(required = false) AgentDtos.AgentQueryReq req) {
        return Result.success(agentService.list(req));
    }

    @OperationLog(module = "智能体管理", operation = "查询智能体详情", description = "查询指定智能体的人设、Skill与工具白名单")
    @PostMapping("/detail")
    public Result<AgentDetailVO> detail(@Valid @RequestBody AgentDtos.IdReq req) {
        return Result.success(agentService.detail(req.id()));
    }

    @OperationLog(module = "智能体管理", operation = "新增智能体", description = "创建业务级专职或Supervisor智能体")
    @PostMapping("/create")
    public Result<AgentDetailVO> create(@Valid @RequestBody AgentSaveReq req) {
        return Result.success(agentService.create(req));
    }

    @OperationLog(module = "智能体管理", operation = "更新智能体", description = "修改智能体人设、模型别名、步数限额及能力绑定")
    @PostMapping("/update")
    public Result<AgentDetailVO> update(@Valid @RequestBody AgentSaveReq req) {
        return Result.success(agentService.update(req));
    }

    @OperationLog(module = "智能体管理", operation = "启停智能体", description = "启用或停用指定智能体")
    @PostMapping("/toggle")
    public Result<Void> toggle(@Valid @RequestBody AgentDtos.ToggleReq req) {
        agentService.toggle(req.id(), req.enabled());
        return Result.success();
    }

    @OperationLog(module = "智能体管理", operation = "删除智能体", description = "逻辑删除指定智能体")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody AgentDtos.IdReq req) {
        agentService.delete(req.id());
        return Result.success();
    }
}
