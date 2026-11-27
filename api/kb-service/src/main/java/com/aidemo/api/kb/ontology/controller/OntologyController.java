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
    @GetMapping("/classes/tree")
    public Result<List<ClassNode>> classTree() {
        return Result.success(classService.tree());
    }

    @GetMapping("/classes/{id}")
    public Result<OntClass> getClass(@PathVariable long id) {
        return Result.success(classService.get(id));
    }

    @PostMapping("/classes")
    public Result<OntClass> createClass(@Valid @RequestBody ClassReq req) {
        return Result.success(classService.create(req));
    }

    @RequestMapping(value = {"/classes/{id}", "/classes/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntClass> updateClass(@PathVariable long id, @Valid @RequestBody ClassReq req) {
        return Result.success(classService.update(id, req));
    }

    @RequestMapping(value = {"/classes/{id}", "/classes/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteClass(@PathVariable long id) {
        classService.delete(id);
        return Result.success();
    }

    // ---- Property ----
    @GetMapping("/classes/{classId}/properties")
    public Result<List<OntProperty>> listProperties(@PathVariable long classId) {
        return Result.success(propertyService.list(classId));
    }

    @PostMapping("/classes/{classId}/properties")
    public Result<OntProperty> createProperty(@PathVariable long classId, @Valid @RequestBody PropertyReq req) {
        return Result.success(propertyService.create(classId, req));
    }

    @RequestMapping(value = {"/properties/{id}", "/properties/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntProperty> updateProperty(@PathVariable long id, @Valid @RequestBody PropertyReq req) {
        return Result.success(propertyService.update(id, req));
    }

    @RequestMapping(value = {"/properties/{id}", "/properties/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteProperty(@PathVariable long id) {
        propertyService.delete(id);
        return Result.success();
    }

    // ---- Relation ----
    @GetMapping("/relations")
    public Result<List<OntRelation>> listRelations(@RequestParam(required = false) Long classId) {
        return Result.success(relationService.list(classId));
    }

    @PostMapping("/relations")
    public Result<OntRelation> createRelation(@Valid @RequestBody RelationReq req) {
        return Result.success(relationService.create(req));
    }

    @RequestMapping(value = {"/relations/{id}", "/relations/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<OntRelation> updateRelation(@PathVariable long id, @Valid @RequestBody RelationReq req) {
        return Result.success(relationService.update(id, req));
    }

    @RequestMapping(value = {"/relations/{id}", "/relations/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteRelation(@PathVariable long id) {
        relationService.delete(id);
        return Result.success();
    }
}
