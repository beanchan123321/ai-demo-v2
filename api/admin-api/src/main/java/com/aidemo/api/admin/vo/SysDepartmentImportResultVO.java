//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.admin.vo;

import lombok.Data;

import java.util.List;

/**
 * 部门批量导入结果。
 */
@Data
public class SysDepartmentImportResultVO {

    /** 总行数（不含表头） */
    private int total;

    /** 成功数 */
    private int success;

    /** 失败数 */
    private int fail;

    /** 失败明细（Excel 行号从 2 开始，1 为表头） */
    private List<RowError> errors;

    @Data
    public static class RowError {
        /** Excel 行号（含表头，从 2 开始） */
        private int row;
        /** 部门名称 */
        private String deptName;
        /** 失败原因 */
        private String reason;

        public RowError() {}

        public RowError(int row, String deptName, String reason) {
            this.row = row;
            this.deptName = deptName;
            this.reason = reason;
        }
    }
}
