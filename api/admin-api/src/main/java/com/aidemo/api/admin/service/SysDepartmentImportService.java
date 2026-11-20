//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.vo.SysDepartmentImportResultVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 部门批量导入 Service：Excel 模板下载 + 批量导入。
 */
public interface SysDepartmentImportService {

    /**
     * 批量导入部门（逐行校验，失败行跳过并记录原因）。
     * 支持通过「上级部门名称」引用同文件中的其他部门，自动多轮解析父子层级。
     */
    SysDepartmentImportResultVO importDepts(MultipartFile file, String operator);

    /**
     * 生成导入模板。
     */
    byte[] generateTemplate();
}
