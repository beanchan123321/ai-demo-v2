//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.entity.DwPublishedApi;
import com.aidemo.api.warehouse.vo.PublishedApiRequest;
import com.aidemo.api.warehouse.provider.QueryResult;

public interface PublishedApiService {

    /** 发布数据集为对外 API（生成 apiCode 与 token） */
    DwPublishedApi publish(PublishedApiRequest request, String userId);

    /** 查询数据集已发布的接口（未发布返回 null） */
    DwPublishedApi getByDataset(Long datasetId);

    /** 更新接口信息（名称/描述）与启用/停用状态 */
    DwPublishedApi update(Long id, PublishedApiRequest request);

    /** 重新生成访问令牌（旧 token 立即失效） */
    DwPublishedApi refreshToken(Long id);

    /** 删除发布接口（逻辑删除） */
    void delete(Long id);

    /**
     * 开放访问查询：按 apiCode + token 鉴权（接口必须启用），返回数据集分页数据。
     * 供免网关 JWT 的开放端点 GET /api/warehouse/open/{code} 调用。
     */
    QueryResult queryOpen(String code, String token, Integer pageNum, Integer pageSize);
}
