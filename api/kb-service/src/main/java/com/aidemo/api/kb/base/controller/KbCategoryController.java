package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.CategoryReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.vo.CategoryNode;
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

@RestController
@RequestMapping("/api/kb/categories")
public class KbCategoryController {

    private final KbCategoryService service;

    public KbCategoryController(KbCategoryService service) {
        this.service = service;
    }

    @GetMapping("/tree")
    public Result<List<CategoryNode>> tree(@RequestParam long kbId) {
        return Result.success(service.tree(kbId));
    }

    @PostMapping
    public Result<KbCategory> create(@Valid @RequestBody CategoryReq req) {
        return Result.success(service.create(req));
    }

    @RequestMapping(value = {"/{id}", "/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbCategory> update(@PathVariable long id, @Valid @RequestBody CategoryReq req) {
        return Result.success(service.update(id, req));
    }

    @RequestMapping(value = {"/{id}", "/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        service.delete(id);
        return Result.success();
    }
}
