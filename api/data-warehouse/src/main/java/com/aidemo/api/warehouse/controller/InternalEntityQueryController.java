package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.impl.EntityKeyQueryService;
import com.aidemo.api.warehouse.vo.EntityQueryDtos;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ontology 主键桥接：按实体主键参数化批量查询 Doris（供 ai-agent-service DAG 的 DW 节点调用）。
 */
@RestController
@RequestMapping("/internal/ontology")
@RequiredArgsConstructor
public class InternalEntityQueryController {

    private final EntityKeyQueryService entityKeyQueryService;

    @PostMapping("/entity-query")
    public Result<EntityQueryDtos.EntityQueryResult> entityQuery(@Valid @RequestBody EntityQueryDtos.EntityQueryReq req) {
        return Result.success(entityKeyQueryService.query(req));
    }
}
