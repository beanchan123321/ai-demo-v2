package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntKnowledgeBinding;
import com.aidemo.api.ontology.entity.OntVersionSnapshot;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OntBindingMapper {

    // Data Binding
    List<OntDataBinding> listDataBindings(@Param("tenantId") long tenantId, @Param("classId") Long classId);
    OntDataBinding findDataBinding(@Param("tenantId") long tenantId, @Param("id") long id);
    int insertDataBinding(OntDataBinding item);
    int updateDataBinding(OntDataBinding item);
    int updateDataBindingDrift(@Param("tenantId") long tenantId, @Param("id") long id, @Param("driftStatus") String driftStatus);
    int deleteDataBinding(@Param("tenantId") long tenantId, @Param("id") long id);
    int deleteAllDataBindingsByTenant(@Param("tenantId") long tenantId);

    // Knowledge Binding
    List<OntKnowledgeBinding> listKnowledgeBindings(@Param("tenantId") long tenantId, @Param("classId") Long classId);
    OntKnowledgeBinding findKnowledgeBinding(@Param("tenantId") long tenantId, @Param("id") long id);
    int insertKnowledgeBinding(OntKnowledgeBinding item);
    int updateKnowledgeBinding(OntKnowledgeBinding item);
    int updateKnowledgeBindingDrift(@Param("tenantId") long tenantId, @Param("id") long id, @Param("driftStatus") String driftStatus);
    int deleteKnowledgeBinding(@Param("tenantId") long tenantId, @Param("id") long id);
    int deleteAllKnowledgeBindingsByTenant(@Param("tenantId") long tenantId);

    // Action Binding
    List<OntAction> listActions(@Param("tenantId") long tenantId, @Param("classId") Long classId);
    List<OntAction> listAvailableActions(@Param("tenantId") long tenantId, @Param("classId") Long classId);
    OntAction findAction(@Param("tenantId") long tenantId, @Param("id") long id);
    OntAction findActionByCode(@Param("tenantId") long tenantId, @Param("actionCode") String actionCode);
    int insertAction(OntAction item);
    int updateAction(OntAction item);
    int updateActionDrift(@Param("tenantId") long tenantId, @Param("id") long id, @Param("driftStatus") String driftStatus);
    int deleteAction(@Param("tenantId") long tenantId, @Param("id") long id);
    int deleteAllActionsByTenant(@Param("tenantId") long tenantId);

    // Version Snapshot
    int insertSnapshot(OntVersionSnapshot snapshot);
    OntVersionSnapshot findSnapshotById(@Param("tenantId") long tenantId, @Param("id") long id);
    List<OntVersionSnapshot> listSnapshots(@Param("tenantId") long tenantId);

    // Catalog Aggregation（批量计数，避免按类 N+1）
    List<ClassCount> countDataBindingsByClass(@Param("tenantId") long tenantId);
    List<ClassCount> countKnowledgeBindingsByClass(@Param("tenantId") long tenantId);
    List<ClassCount> countActionsByClass(@Param("tenantId") long tenantId);

    /**
     * 按本体类聚合的计数行：total 为该类绑定总数，enabled 为启用数。
     */
    @Data
    class ClassCount {
        private Long classId;
        private Long total;
        private Long enabled;
    }
}
