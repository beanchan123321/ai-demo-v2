package com.aidemo.api.kb.ontology.controller;

import com.aidemo.api.kb.ontology.dto.ClassReq;
import com.aidemo.api.kb.ontology.dto.PropertyReq;
import com.aidemo.api.kb.ontology.dto.RelationReq;
import com.aidemo.api.kb.ontology.entity.OntClass;
import com.aidemo.api.kb.ontology.entity.OntProperty;
import com.aidemo.api.kb.ontology.entity.OntRelation;
import com.aidemo.api.kb.ontology.service.OntClassService;
import com.aidemo.api.kb.ontology.service.OntPropertyService;
import com.aidemo.api.kb.ontology.service.OntRelationService;
import com.aidemo.api.kb.ontology.vo.ClassNode;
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

@OperationLog(module = "知识库本体", operation = "本体建模")
@RestController
@RequestMapping("/api/kb/ontology")
public class OntologyController {

    private final OntClassService classService;
    private final OntPropertyService propertyService;
    private final OntRelationService relationService;

    public OntologyController(OntClassService classService, OntPropertyService propertyService,
                              OntRelationService relationService) {
        this.classService = classService;
        this.propertyService = propertyService;
        this.relationService = relationService;
    }

    // ---- Class ----
    @OperationLog(module = "知识库本体", operation = "查询本体类树", description = "查询本体概念类树形结构")
    @RequestMapping(value = "/classes/tree", method = {RequestMethod.GET, RequestMethod.POST})
    public Result<List<ClassNode>> classTree() {
        return Result.success(classService.tree());
    }

    @OperationLog(module = "知识库本体", operation = "查询本体类详情", description = "查询指定本体概念类详情")
    @RequestMapping(value = {"/classes/{id}", "/classes/{id}/detail"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<OntClass> getClass(@PathVariable long id) {
        return Result.success(classService.get(id));
    }

    @OperationLog(module = "知识库本体", operation = "新增本体类", description = "创建新的本体概念类")
    @PostMapping("/classes")
    public Result<OntClass> createClass(@Valid @RequestBody ClassReq req) {
        return Result.success(classService.create(req));
    }

    @OperationLog(module = "知识库本体", operation = "更新本体类", description = "修改本体概念类定义")
    @RequestMapping(value = {"/classes/{id}", "/classes/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntClass> updateClass(@PathVariable long id, @Valid @RequestBody ClassReq req) {
        return Result.success(classService.update(id, req));
    }

    @OperationLog(module = "知识库本体", operation = "删除本体类", description = "软删除本体概念类")
    @RequestMapping(value = {"/classes/{id}", "/classes/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteClass(@PathVariable long id) {
        classService.delete(id);
        return Result.success();
    }

    // ---- Property ----
    @OperationLog(module = "知识库本体", operation = "查询本体属性", description = "查询本体概念类下的属性列表")
    @RequestMapping(value = {"/classes/{classId}/properties", "/classes/{classId}/properties/list"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<List<OntProperty>> listProperties(@PathVariable long classId) {
        return Result.success(propertyService.list(classId));
    }

    @OperationLog(module = "知识库本体", operation = "新增本体属性", description = "为本体概念类添加属性定义")
    @PostMapping("/classes/{classId}/properties")
    public Result<OntProperty> createProperty(@PathVariable long classId, @Valid @RequestBody PropertyReq req) {
        return Result.success(propertyService.create(classId, req));
    }

    @OperationLog(module = "知识库本体", operation = "更新本体属性", description = "修改本体属性定义")
    @RequestMapping(value = {"/properties/{id}", "/properties/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntProperty> updateProperty(@PathVariable long id, @Valid @RequestBody PropertyReq req) {
        return Result.success(propertyService.update(id, req));
    }

    @OperationLog(module = "知识库本体", operation = "删除本体属性", description = "软删除本体属性")
    @RequestMapping(value = {"/properties/{id}", "/properties/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteProperty(@PathVariable long id) {
        propertyService.delete(id);
        return Result.success();
    }

    // ---- Relation ----
    public record RelationQueryReq(Long classId) {}

    @OperationLog(module = "知识库本体", operation = "查询本体关系", description = "查询本体概念类之间的语义关系列表")
    @PostMapping("/relations/list")
    public Result<List<OntRelation>> listRelationsPost(@RequestBody(required = false) RelationQueryReq req) {
        return Result.success(relationService.list(req != null ? req.classId() : null));
    }

    @OperationLog(module = "知识库本体", operation = "查询本体关系", description = "查询本体概念类之间的语义关系列表")
    @GetMapping("/relations")
    public Result<List<OntRelation>> listRelations(@RequestParam(required = false) Long classId) {
        return Result.success(relationService.list(classId));
    }

    @OperationLog(module = "知识库本体", operation = "新增本体关系", description = "创建本体概念类之间的语义关系")
    @PostMapping("/relations")
    public Result<OntRelation> createRelation(@Valid @RequestBody RelationReq req) {
        return Result.success(relationService.create(req));
    }

    @OperationLog(module = "知识库本体", operation = "更新本体关系", description = "修改本体语义关系定义")
    @RequestMapping(value = {"/relations/{id}", "/relations/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntRelation> updateRelation(@PathVariable long id, @Valid @RequestBody RelationReq req) {
        return Result.success(relationService.update(id, req));
    }

    @OperationLog(module = "知识库本体", operation = "删除本体关系", description = "软删除本体语义关系")
    @RequestMapping(value = {"/relations/{id}", "/relations/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteRelation(@PathVariable long id) {
        relationService.delete(id);
        return Result.success();
    }
}
