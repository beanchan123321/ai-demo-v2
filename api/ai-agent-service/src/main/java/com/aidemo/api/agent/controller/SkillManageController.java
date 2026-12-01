package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.SkillDetailVO;
import com.aidemo.api.agent.dto.SkillSaveReq;
import com.aidemo.api.agent.service.SkillManageService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@OperationLog(module = "技能中心", operation = "业务技能管理")
@RestController
@RequestMapping("/api/agent/skills")
@RequiredArgsConstructor
public class SkillManageController {

    private final SkillManageService skillService;

    @OperationLog(module = "技能中心", operation = "查询技能列表", description = "查询业务级声明式Skill列表")
    @PostMapping("/list")
    public Result<List<SkillDetailVO>> list(@RequestBody(required = false) AgentDtos.SkillQueryReq req) {
        return Result.success(skillService.list(req));
    }

    @OperationLog(module = "技能中心", operation = "查询技能详情", description = "查询Skill的SOP正文与绑定工具清单")
    @PostMapping("/detail")
    public Result<SkillDetailVO> detail(@Valid @RequestBody AgentDtos.IdReq req) {
        return Result.success(skillService.detail(req.id()));
    }

    @OperationLog(module = "技能中心", operation = "新增技能", description = "创建声明式Markdown业务技能")
    @PostMapping("/create")
    public Result<SkillDetailVO> create(@Valid @RequestBody SkillSaveReq req) {
        return Result.success(skillService.create(req));
    }

    @OperationLog(module = "技能中心", operation = "更新技能", description = "更新Skill描述、SOP正文及工具绑定")
    @PostMapping("/update")
    public Result<SkillDetailVO> update(@Valid @RequestBody SkillSaveReq req) {
        return Result.success(skillService.update(req));
    }

    @OperationLog(module = "技能中心", operation = "发布技能", description = "将草稿态技能发布为可被Agent渐进式加载状态")
    @PostMapping("/publish")
    public Result<SkillDetailVO> publish(@Valid @RequestBody AgentDtos.IdReq req) {
        return Result.success(skillService.publish(req.id()));
    }

    @OperationLog(module = "技能中心", operation = "导入SKILL.md", description = "解析YAML frontmatter与Markdown正文导入技能")
    @PostMapping("/import-md")
    public Result<SkillDetailVO> importMd(@Valid @RequestBody AgentDtos.SkillMdImportReq req) {
        return Result.success(skillService.importSkillMd(req.markdown()));
    }

    @OperationLog(module = "技能中心", operation = "导出SKILL.md", description = "将技能导出为标准SKILL.md格式文本")
    @PostMapping("/export-md")
    public Result<Map<String, String>> exportMd(@Valid @RequestBody AgentDtos.IdReq req) {
        return Result.success(Map.of("markdown", skillService.exportSkillMd(req.id())));
    }

    @OperationLog(module = "技能中心", operation = "删除技能", description = "逻辑删除指定业务技能")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody AgentDtos.IdReq req) {
        skillService.delete(req.id());
        return Result.success();
    }
}
