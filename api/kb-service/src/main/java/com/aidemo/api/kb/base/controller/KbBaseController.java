package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.vo.VisibleSpaceTreeNode;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "知识库空间", operation = "空间管理")
@RestController
@RequestMapping("/api/kb/bases")
public class KbBaseController {

    private final KbBaseService service;

    public KbBaseController(KbBaseService service) {
        this.service = service;
    }

    @OperationLog(module = "知识库空间", operation = "新增知识库空间", description = "创建知识库空间及默认RAG检索参数")
    @PostMapping
    public Result<KbBase> create(@Valid @RequestBody KbBaseReq req) {
        return Result.success(service.create(req));
    }

    @OperationLog(module = "知识库空间", operation = "更新知识库空间", description = "修改知识库空间名称、权限与RAG策略")
    @RequestMapping(value = {"/{id}", "/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbBase> update(@PathVariable long id, @Valid @RequestBody KbBaseReq req) {
        return Result.success(service.update(id, req));
    }

    @OperationLog(module = "知识库空间", operation = "删除知识库空间", description = "逻辑删除知识库空间")
    @RequestMapping(value = {"/{id}", "/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        service.delete(id);
        return Result.success();
    }

    @OperationLog(module = "知识库空间", operation = "查询知识库详情", description = "根据ID查询知识库空间详情与RAG配置")
    @RequestMapping(value = {"/{id}", "/{id}/detail"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<KbBase> get(@PathVariable long id) {
        return Result.success(service.get(id));
    }

    @OperationLog(module = "知识库空间", operation = "分页查询知识库", description = "分页查询当前用户可见的知识库空间列表")
    @PostMapping("/list")
    public Result<PageResult<KbBase>> pagePost(@RequestBody(required = false) KbBaseQuery query) {
        return Result.success(service.page(query != null ? query : new KbBaseQuery()));
    }

    @OperationLog(module = "知识库空间", operation = "分页查询知识库", description = "分页查询当前用户可见的知识库空间列表")
    @GetMapping
    public Result<PageResult<KbBase>> page(KbBaseQuery query) {
        return Result.success(service.page(query));
    }

    @OperationLog(module = "知识库空间", operation = "查询可见空间树", description = "查询知识库空间与分类树形结构")
    @RequestMapping(value = "/visible-tree", method = {RequestMethod.GET, RequestMethod.POST})
    public Result<List<VisibleSpaceTreeNode>> visibleTree() {
        return Result.success(service.visibleTree());
    }
}
