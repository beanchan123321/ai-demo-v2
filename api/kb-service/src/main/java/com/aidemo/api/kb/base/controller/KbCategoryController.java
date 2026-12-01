package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.CategoryReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.vo.CategoryNode;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@OperationLog(module = "知识库分类", operation = "分类树管理")
@RestController
@RequestMapping("/api/kb/categories")
public class KbCategoryController {

    private final KbCategoryService service;

    public KbCategoryController(KbCategoryService service) {
        this.service = service;
    }

    public record CategoryTreeReq(long kbId) {}

    @OperationLog(module = "知识库分类", operation = "查询分类树", description = "查询指定知识库的树形分类结构")
    @PostMapping("/tree")
    public Result<List<CategoryNode>> treePost(@RequestBody CategoryTreeReq req) {
        return Result.success(service.tree(req.kbId()));
    }

    @OperationLog(module = "知识库分类", operation = "查询分类树", description = "查询指定知识库的树形分类结构")
    @GetMapping("/tree")
    public Result<List<CategoryNode>> tree(@RequestParam long kbId) {
        return Result.success(service.tree(kbId));
    }

    @OperationLog(module = "知识库分类", operation = "新增分类", description = "在知识库下创建文档分类节点")
    @PostMapping
    public Result<KbCategory> create(@Valid @RequestBody CategoryReq req) {
        return Result.success(service.create(req));
    }

    @OperationLog(module = "知识库分类", operation = "更新分类", description = "修改文档分类名称与排序")
    @RequestMapping(value = {"/{id}", "/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbCategory> update(@PathVariable long id, @Valid @RequestBody CategoryReq req) {
        return Result.success(service.update(id, req));
    }

    @OperationLog(module = "知识库分类", operation = "删除分类", description = "软删除文档分类节点")
    @RequestMapping(value = {"/{id}", "/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        service.delete(id);
        return Result.success();
    }
}
