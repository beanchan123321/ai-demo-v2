// 微应用注册中心服务：分页/启用清单/新增/编辑/逻辑删除/启停
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.vo.MicroAppQuery;
import com.aidemo.api.admin.vo.MicroAppRequest;
import com.aidemo.api.admin.vo.MicroAppVO;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 微应用注册中心服务。
 */
public interface MicroAppService {

    /** 分页查询（keyword 模糊 appCode/appName，status 空串忽略，仅 deleted=0） */
    PageResult<MicroAppVO> page(MicroAppQuery query);

    /** Shell 启动用启用清单（status=1 AND deleted=0，sort_order asc） */
    List<MicroAppVO> listEnabled();

    /** 新增，返回新 id */
    Long save(MicroAppRequest request);

    /** 编辑（appCode 不可修改，入参忽略） */
    void update(MicroAppRequest request);

    /** 逻辑删除 */
    void delete(Long id);

    /** 启停（status 0/1） */
    void updateStatus(Long id, Integer status);
}
