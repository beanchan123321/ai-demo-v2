package com.aidemo.api.ontology.controller;

import com.aidemo.api.ontology.config.OntologyPermissionChecker;
import com.aidemo.api.ontology.dto.EntityBindingDtos;
import com.aidemo.api.ontology.entity.OntEntityKeyRule;
import com.aidemo.api.ontology.service.OntEntityKeyRuleService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * KnowledgeEntityBinding：实体主键抽取规则管理与实体绑定查询（供 Agent 主键桥接）。
 */
@OperationLog(module = "企业本体中枢", operation = "实体主键绑定")
@RestController
@RequestMapping("/api/ontology")
@RequiredArgsConstructor
public class OntologyEntityBindingController {

    private final OntEntityKeyRuleService entityKeyRuleService;
    private final OntologyPermissionChecker permissionChecker;

    @OperationLog(module = "企业本体中枢", operation = "保存实体主键规则", description = "配置本体类在知识库侧的实体主键抽取策略")
    @PostMapping("/bindings/entity-key/save")
    public Result<OntEntityKeyRule> save(@Valid @RequestBody EntityBindingDtos.SaveEntityKeyRuleReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(entityKeyRuleService.save(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "查询实体绑定", description = "按本体类编码返回主键抽取规则与数据绑定主键列")
    @GetMapping("/classes/{code}/entity-binding")
    public Result<EntityBindingDtos.EntityBindingVO> entityBinding(@PathVariable("code") String code) {
        return Result.success(entityKeyRuleService.getEntityBinding(code));
    }
}
