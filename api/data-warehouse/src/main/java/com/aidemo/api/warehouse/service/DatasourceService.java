package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.provider.CheckResult;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.provider.TableInfo;
import com.aidemo.api.warehouse.vo.DatasourceRequest;
import com.aidemo.api.warehouse.vo.DatasourceVO;
import com.aidemo.common.result.PageResult;

import java.util.List;

public interface DatasourceService {

    /** 分页查询数据源 */
    PageResult<DatasourceVO> page(String type, String keyword, int pageNum, int pageSize);

    /** 按数据源 ID 取 configuration JSON（内部使用） //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
    String getConfigurationById(Long id);

    /** 查询详情 */
    DatasourceVO getById(Long id);

    /** 数据源详情：元信息 + 引用数据集清单（不回传敏感配置） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    java.util.Map<String, Object> getDetail(Long id);

    /** 新增数据源（operatorName：网关注入的操作人，记入 create_by 作为归属校验凭据 //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB） */
    void create(DatasourceRequest request, String operatorName);

    /** 编辑数据源（operatorId/operatorName 用于归属校验：创建者本人 或 权限快照含管理权限码 //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB） */
    void update(Long id, DatasourceRequest request, String operatorId, String operatorName);

    /** 删除数据源（operatorId/operatorName 用于归属校验：创建者本人 或 权限快照含管理权限码 //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB） */
    void delete(Long id, String operatorId, String operatorName);

    /** 复制数据源（生成"-副本"名称，返回新数据源 ID；operatorName 记入副本 create_by //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB） */
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    Long copy(Long id, String operatorName);

    /** 测试连接（表单传入） */
    CheckResult validate(DatasourceRequest request);

    /** 测试连接（已保存的数据源） */
    CheckResult validateById(Long id);

    /** 获取数据源下的表列表 */
    List<TableInfo> getTables(Long id);

    /** 获取表字段列表 */
    List<FieldInfo> getTableFields(Long id, String tableName);
}
