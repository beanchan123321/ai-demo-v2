//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.vo.SysUserImportResultVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户批量导入服务（Excel，参照主流后台的用户导入）。
 */
public interface SysUserImportService {

    /**
     * 从 Excel 批量导入用户。
     * 列：用户名*、姓名*、密码（空则由系统逐用户随机生成强口令，首次登录强制改密）、部门ID、岗位、
     *     手机号、邮箱、性别（男/女，空则未知）、角色ID（逗号分隔）。
     * 校验失败的行跳过并记录原因，成功行独立落库（部分成功）。
     *
     * @param file    Excel 文件（.xlsx）
     * @param operator 操作人
     * @return 导入结果统计与失败明细
     */
    SysUserImportResultVO importUsers(MultipartFile file, String operator);

    /** 生成导入模板（表头 + 示例行）供下载 */
    byte[] generateTemplate();

    /**
     * 导出用户 xlsx，列与顺序与用户列表页表格一致：
     * 用户名 / 真实姓名 / 手机号 / 邮箱 / 性别 / 角色 / 角色组 / 单位 / 岗位 / 状态 / 最后登录时间 / 创建时间。
     *
     * <p>ids 非空只导出勾选用户；ids 为空按 username/status/departmentId 导出全部匹配用户（不分页）。</p>
     *
     * @param ids          勾选的用户 ID（可为空）
     * @param username     用户名模糊匹配（可为空）
     * @param status       状态过滤（可为空）
     * @param departmentId 单位（部门）过滤（可为空）
     */
    byte[] exportUsers(java.util.List<Long> ids, String username, Integer status, Long departmentId);
}
