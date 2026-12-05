package com.aidemo.api.ontology.controller;

import com.aidemo.api.ontology.config.OntologyPermissionChecker;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntKnowledgeBinding;
import com.aidemo.api.ontology.entity.OntProperty;
import com.aidemo.api.ontology.entity.OntRelation;
import com.aidemo.api.ontology.entity.OntVersionSnapshot;
import com.aidemo.api.ontology.service.ApprovalTicketService;
import com.aidemo.api.ontology.service.OntBindingService;
import com.aidemo.api.ontology.service.OntGovernanceService;
import com.aidemo.api.ontology.service.OntModelService;
import com.aidemo.api.ontology.service.OntSemanticEngineService;
import com.aidemo.api.ontology.vo.ClassNode;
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

import java.util.List;

@OperationLog(module = "企业本体中枢", operation = "本体与三绑定管理")
@RestController
@RequestMapping("/api/ontology")
@RequiredArgsConstructor
public class OntologyHubController {

    private final OntModelService modelService;
    private final OntBindingService bindingService;
    private final OntSemanticEngineService semanticEngineService;
    private final OntGovernanceService governanceService;
    private final OntologyPermissionChecker permissionChecker;

    // ---- Class ----
    @OperationLog(module = "企业本体中枢", operation = "查询本体类树", description = "查询租户本体概念类树形结构")
    @PostMapping("/classes/tree")
    public Result<List<ClassNode>> classTree() {
        return Result.success(modelService.classTree());
    }

    @OperationLog(module = "企业本体中枢", operation = "查询本体类目录", description = "按编码去重返回可用本体类及其绑定计数，供 Agent 发现使用")
    @GetMapping("/classes/catalog")
    public Result<OntologyHubDtos.ClassCatalogVO> classCatalog() {
        return Result.success(bindingService.classCatalog());
    }

    @OperationLog(module = "企业本体中枢", operation = "查询本体类详情", description = "查询指定本体概念类详情")
    @PostMapping("/classes/detail")
    public Result<OntClass> classDetail(@Valid @RequestBody OntologyDtos.IdReq req) {
        return Result.success(modelService.getClass(req.id()));
    }

    @OperationLog(module = "企业本体中枢", operation = "新增本体类", description = "创建新的本体概念类")
    @PostMapping("/classes/create")
    public Result<OntClass> createClass(@Valid @RequestBody OntologyDtos.ClassReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(modelService.createClass(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "更新本体类", description = "更新本体概念类及同义词")
    @PostMapping("/classes/update")
    public Result<OntClass> updateClass(@Valid @RequestBody OntologyDtos.ClassReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(modelService.updateClass(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除本体类", description = "逻辑删除指定本体概念类")
    @PostMapping("/classes/delete")
    public Result<Void> deleteClass(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        modelService.deleteClass(req.id());
        return Result.success();
    }

    // ---- Property ----
    @OperationLog(module = "企业本体中枢", operation = "查询本体属性", description = "查询指定本体类下的属性与指标口径")
    @PostMapping("/properties/list")
    public Result<List<OntProperty>> listProperties(@Valid @RequestBody OntologyDtos.IdReq req) {
        return Result.success(modelService.listProperties(req.id()));
    }

    @OperationLog(module = "企业本体中枢", operation = "新增本体属性", description = "为本体类添加属性或指标定义")
    @PostMapping("/properties/create")
    public Result<OntProperty> createProperty(@Valid @RequestBody OntologyDtos.PropertyReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(modelService.createProperty(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "更新本体属性", description = "更新本体属性或指标公式")
    @PostMapping("/properties/update")
    public Result<OntProperty> updateProperty(@Valid @RequestBody OntologyDtos.PropertyReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(modelService.updateProperty(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除本体属性", description = "逻辑删除本体属性")
    @PostMapping("/properties/delete")
    public Result<Void> deleteProperty(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        modelService.deleteProperty(req.id());
        return Result.success();
    }

    // ---- Relation ----
    @OperationLog(module = "企业本体中枢", operation = "查询本体关系", description = "查询本体概念关系列表")
    @PostMapping("/relations/list")
    public Result<List<OntRelation>> listRelations(@RequestBody(required = false) OntologyDtos.BindingQueryReq req) {
        return Result.success(modelService.listRelations(req != null ? req.classId() : null));
    }

    @OperationLog(module = "企业本体中枢", operation = "新增本体关系", description = "创建本体概念关系")
    @PostMapping("/relations/create")
    public Result<OntRelation> createRelation(@Valid @RequestBody OntologyDtos.RelationReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(modelService.createRelation(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除本体关系", description = "逻辑删除本体概念关系")
    @PostMapping("/relations/delete")
    public Result<Void> deleteRelation(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        modelService.deleteRelation(req.id());
        return Result.success();
    }

    // ---- Data Binding ----
    @OperationLog(module = "企业本体中枢", operation = "查询数据绑定", description = "查询本体类的数据集与物理表映射绑定")
    @PostMapping("/bindings/data/list")
    public Result<List<OntDataBinding>> listDataBindings(@RequestBody(required = false) OntologyDtos.BindingQueryReq req) {
        return Result.success(bindingService.listDataBindings(req != null ? req.classId() : null));
    }

    @OperationLog(module = "企业本体中枢", operation = "保存数据绑定", description = "新增或更新本体数据绑定与行级脱敏配置")
    @PostMapping("/bindings/data/save")
    public Result<OntDataBinding> saveDataBinding(@Valid @RequestBody OntologyDtos.DataBindingReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        return Result.success(bindingService.saveDataBinding(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除数据绑定", description = "删除指定的本体数据绑定")
    @PostMapping("/bindings/data/delete")
    public Result<Void> deleteDataBinding(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        bindingService.deleteDataBinding(req.id());
        return Result.success();
    }

    // ---- Knowledge Binding ----
    @OperationLog(module = "企业本体中枢", operation = "查询知识绑定", description = "查询本体类与知识空间/文档/Wiki的关联绑定")
    @PostMapping("/bindings/knowledge/list")
    public Result<List<OntKnowledgeBinding>> listKnowledgeBindings(@RequestBody(required = false) OntologyDtos.BindingQueryReq req) {
        return Result.success(bindingService.listKnowledgeBindings(req != null ? req.classId() : null));
    }

    @OperationLog(module = "企业本体中枢", operation = "保存知识绑定", description = "新增或更新本体知识绑定")
    @PostMapping("/bindings/knowledge/save")
    public Result<OntKnowledgeBinding> saveKnowledgeBinding(@Valid @RequestBody OntologyDtos.KnowledgeBindingReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        return Result.success(bindingService.saveKnowledgeBinding(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除知识绑定", description = "删除指定的本体知识绑定")
    @PostMapping("/bindings/knowledge/delete")
    public Result<Void> deleteKnowledgeBinding(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        bindingService.deleteKnowledgeBinding(req.id());
        return Result.success();
    }

    // ---- Action Binding ----
    @OperationLog(module = "企业本体中枢", operation = "查询行动绑定", description = "查询本体类绑定的Tool与Skill行动定义")
    @PostMapping("/actions/list")
    public Result<List<OntAction>> listActions(@RequestBody(required = false) OntologyDtos.BindingQueryReq req) {
        return Result.success(bindingService.listActions(req != null ? req.classId() : null));
    }

    @OperationLog(module = "企业本体中枢", operation = "查询可用行动", description = "仅返回启用中的本体行动，供 Agent 动作发现使用")
    @PostMapping("/actions/available")
    public Result<List<OntAction>> listAvailableActions(@RequestBody(required = false) OntologyDtos.BindingQueryReq req) {
        return Result.success(bindingService.listAvailableActions(req != null ? req.classId() : null));
    }

    @OperationLog(module = "企业本体中枢", operation = "保存行动绑定", description = "新增或更新本体行动绑定及权限审批护栏")
    @PostMapping("/actions/save")
    public Result<OntAction> saveAction(@Valid @RequestBody OntologyDtos.ActionReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        return Result.success(bindingService.saveAction(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "删除行动绑定", description = "删除指定的本体行动绑定")
    @PostMapping("/actions/delete")
    public Result<Void> deleteAction(@Valid @RequestBody OntologyDtos.IdReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        bindingService.deleteAction(req.id());
        return Result.success();
    }

    // ---- Step 3B: Semantic Context, Preview, Action Dry-Run/Dispatch, Governance ----
    @OperationLog(module = "企业本体中枢", operation = "查询统一语义上下文", description = "合并平台基线与租户扩展返回统一语义上下文")
    @GetMapping("/classes/{code}/semantic-context")
    public Result<OntologyHubDtos.SemanticContextVO> semanticContext(@PathVariable("code") String code) {
        return Result.success(semanticEngineService.getSemanticContext(code));
    }

    @OperationLog(module = "企业本体中枢", operation = "受控对象预览", description = "带行级权限下推与列级脱敏的受控对象预览")
    @PostMapping("/classes/{code}/preview-objects")
    public Result<OntologyHubDtos.PreviewObjectsVO> previewObjects(
            @PathVariable("code") String code,
            @RequestBody(required = false) @Valid OntologyHubDtos.PreviewObjectsReq req) {
        return Result.success(semanticEngineService.previewObjects(code, req));
    }

    @OperationLog(module = "企业本体中枢", operation = "动作预演", description = "预演本体动作受影响对象与映射参数并校验权限")
    @PostMapping("/actions/{actionCode}/dry-run")
    public Result<OntologyHubDtos.ActionDryRunVO> dryRunAction(
            @PathVariable("actionCode") String actionCode,
            @RequestBody(required = false) OntologyHubDtos.ActionDryRunReq req) {
        return Result.success(semanticEngineService.dryRunAction(actionCode, req));
    }

    @OperationLog(module = "企业本体中枢", operation = "动作执行分派", description = "校验权限与审批状态后转发 ai-agent-service 执行")
    @PostMapping("/actions/{actionCode}/dispatch")
    public Result<OntologyHubDtos.ActionDispatchVO> dispatchAction(
            @PathVariable("actionCode") String actionCode,
            @RequestBody(required = false) OntologyHubDtos.ActionDispatchReq req) {
        return Result.success(semanticEngineService.dispatchAction(actionCode, req));
    }

    @OperationLog(module = "企业本体中枢", operation = "动作审批确认", description = "批准高危本体动作一次性审批票据")
    @PostMapping("/actions/approval/{ticketId}/approve")
    public Result<ApprovalTicketService.TicketRecord> approveActionTicket(@PathVariable("ticketId") String ticketId) {
        permissionChecker.require(OntologyPermissionChecker.PERM_ACTION_APPROVE);
        return Result.success(semanticEngineService.approveActionTicket(ticketId));
    }

    @OperationLog(module = "企业本体中枢", operation = "漂移检测", description = "并发检测数据/知识/动作三绑定与物理资产一致性")
    @PostMapping("/drift-check")
    public Result<OntologyHubDtos.DriftCheckVO> driftCheck(
            @RequestBody(required = false) OntologyHubDtos.DriftCheckReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_BINDING_MANAGE);
        return Result.success(governanceService.driftCheck(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "影响面分析", description = "分析指定本体类的下游依赖与绑定清单")
    @GetMapping("/classes/{code}/impact")
    public Result<OntologyHubDtos.ImpactVO> impactAnalysis(@PathVariable("code") String code) {
        return Result.success(governanceService.impactAnalysis(code));
    }

    @OperationLog(module = "企业本体中枢", operation = "反向生成草稿", description = "根据物理表与字段注释生成 DRAFT 本体与数据绑定")
    @PostMapping("/reverse-draft")
    public Result<OntologyHubDtos.ReverseDraftVO> reverseDraft(
            @Valid @RequestBody OntologyHubDtos.ReverseDraftReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_MODEL_EDIT);
        return Result.success(governanceService.reverseDraft(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "发布本体版本快照", description = "保存全量本体与三绑定快照并广播 RocketMQ 刷新事件")
    @PostMapping("/snapshots/publish")
    public Result<OntVersionSnapshot> publishSnapshot(
            @Valid @RequestBody OntologyHubDtos.PublishSnapshotReq req) {
        permissionChecker.require(OntologyPermissionChecker.PERM_SNAPSHOT_PUBLISH);
        return Result.success(governanceService.publishSnapshot(req));
    }

    @OperationLog(module = "企业本体中枢", operation = "查询本体版本快照列表", description = "查询当前租户的本体版本快照历史")
    @PostMapping("/snapshots/list")
    public Result<List<OntVersionSnapshot>> listSnapshots() {
        return Result.success(governanceService.listSnapshots());
    }

    @OperationLog(module = "企业本体中枢", operation = "回滚本体版本快照", description = "回滚至指定版本快照并广播 RocketMQ 刷新事件")
    @PostMapping("/snapshots/{id}/rollback")
    public Result<OntVersionSnapshot> rollbackSnapshot(@PathVariable("id") long id) {
        permissionChecker.require(OntologyPermissionChecker.PERM_SNAPSHOT_PUBLISH);
        return Result.success(governanceService.rollbackSnapshot(id));
    }
}
