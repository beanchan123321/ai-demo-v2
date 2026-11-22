package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;

/**
 * AI Agent 统一数据查询服务 — 一个接口覆盖全部数据查询能力。
 *
 * <p>将 QueryRequest 中的 fields/filters/groups/metrics/orders/cursor/
 * offset/limit/sample/window/explain/profile/summary 统一转换为
 * Provider 可执行的 SQL 或内存操作。
 */
public interface AiDataQueryService {

    /**
     * 统一查询入口。
     *
     * <p>根据 QueryRequest 的各维度参数，自动构建并执行查询，
     * 返回包含数据行、分页信息、执行计划、列 Profiling、摘要等的统一响应。
     *
     * @param request 统一查询请求
     * @return 统一查询响应
     */
    QueryResponse query(QueryRequest request);
}
