package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.vo.VisibleSpaceTreeNode;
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

@RestController
@RequestMapping("/api/kb/bases")
public class KbBaseController {

    private final KbBaseService service;

    public KbBaseController(KbBaseService service) {
        this.service = service;
    }

    @PostMapping
    public Result<KbBase> create(@Valid @RequestBody KbBaseReq req) {
        return Result.success(service.create(req));
    }

    @RequestMapping(value = {"/{id}", "/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbBase> update(@PathVariable long id, @Valid @RequestBody KbBaseReq req) {
        return Result.success(service.update(id, req));
    }

    @RequestMapping(value = {"/{id}", "/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        service.delete(id);
        return Result.success();
    }

    @GetMapping("/{id}")
    public Result<KbBase> get(@PathVariable long id) {
        return Result.success(service.get(id));
    }

    @GetMapping
    public Result<PageResult<KbBase>> page(KbBaseQuery query) {
        return Result.success(service.page(query));
    }

    @GetMapping("/visible-tree")
    public Result<List<VisibleSpaceTreeNode>> visibleTree() {
        return Result.success(service.visibleTree());
    }
}
