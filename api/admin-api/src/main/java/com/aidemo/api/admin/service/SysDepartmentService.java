package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.vo.SysDepartmentRequest;

import java.util.List;
import java.util.Map;

/**
 * 部门管理 Service
 */
public interface SysDepartmentService {

    /**
     * 获取部门树形结构
     */
    List<Map<String, Object>> getDepartmentTree();

    /**
     * 根据ID查询
     */
    SysDepartment getById(Long id);

    /**
     * 条件查询列表
     */
    List<SysDepartment> list(String name, Integer status);

    /**
     * 新增部门（Service 层完成 VO → 实体拷贝）
     */
    boolean save(SysDepartmentRequest request);

    /**
     * 更新部门（Service 层完成 VO → 实体拷贝，实体内部字段 deleted 等不可被更新）
     */
    boolean updateById(Long id, SysDepartmentRequest request);

    /**
     * 删除部门（逻辑删除，有子部门时不允许删除）
     */
    boolean removeById(Long id);

    /**
     * 查询用户可见部门 ID 列表（超管返回全部部门，普通用户返回所属部门及其下级部门）
     */
    List<Long> getVisibleDepartmentIds(Long userId);
}
