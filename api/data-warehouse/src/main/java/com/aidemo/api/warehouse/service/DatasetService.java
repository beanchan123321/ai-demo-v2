// by [GLM] CHB
package com.aidemo.api.warehouse.service;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.vo.DatasetCalcFieldRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldBatchEditRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetPreviewRequest;
import com.aidemo.api.warehouse.vo.DatasetTableRequest;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.common.result.PageResult;
import java.util.List;
public interface DatasetService {
    PageResult<DatasetTableVO> page(Long groupId, String keyword, int pageNum, int pageSize);
    DatasetTableVO getById(Long id);
    List<DatasetTableVO> listByGroupId(Long groupId);
    /** 创建数据集（operatorName 来自网关注入的操作人，写入 create_by 作为所有权凭据） */
    void create(DatasetTableRequest request, String operatorName);
    /** 更新数据集（先做所有权校验） */
    void update(Long id, DatasetTableRequest request, String operatorName);
    /** 删除数据集（先做所有权校验） */
    void delete(Long id, String operatorName);
    /**
     * 【等保2.0】数据集写操作所有权校验：仅创建者本人（或超管 admin、历史无主数据集）可修改/删除，
     * 防止同角色普通用户横向篡改他人数据集（网关只完成了"已登录+角色路径"级别的粗粒度授权）。
     */
    void assureWriteAccess(Long tableId, String operatorName);
    /** 【等保2.0】按字段定位所属数据集后做所有权校验 */
    void assureFieldWriteAccess(Long fieldId, String operatorName);
    /** 数据集引用关系：panels=引用大屏（图表+过滤组件）、publishedApi=已发布开放接口 */
    // by [GLM] ZR
    // by [GLM] ZR（返回结构扩展为 {panels, publishedApi}）
    java.util.Map<String, Object> getRefPanels(Long datasetId);
    QueryResult preview(DatasetPreviewRequest request);
    /** 带用户上下文的预览（SQL 参数系统注入需要） // by [GLM] ZR */
    QueryResult preview(DatasetPreviewRequest request, Long userId);
    /** 保存计算字段（含表达式试算） */
    // by [GLM] ZR
    DatasetFieldVO saveCalcField(DatasetCalcFieldRequest request);
    /** 字段复制（引用字段：extField=2，origin_name=[源字段ID]，查询时解引用跟随源字段） */
    // by [GLM] ZR
    DatasetFieldVO copyField(Long tableId, Long fieldId);
    /** 试算计算字段表达式，返回 {success, sample, message} */
    // by [GLM] ZR
    java.util.Map<String, Object> validateCalcField(DatasetCalcFieldRequest request);
    List<DatasetFieldVO> getFields(Long tableId);
    void batchEditFields(DatasetFieldBatchEditRequest request);
    void deleteField(Long id);
    /** 获取原始实体（供 DorisSchemaService 使用） */
    DwDatasetTable getEntityById(Long id);
}
