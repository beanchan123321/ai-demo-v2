package com.aidemo.common.result;

import lombok.Data;

import java.io.Serializable;

/**
 * 基础分页查询参数
 */
@Data
public class BasePageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 当前页码
     */
    private Integer pageNum = 1;

    /**
     * 每页数量
     */
    private Integer pageSize = 10;

    /** 显式 getter：Lombok 生成的实现 Sonar 不可见（S1450/S9438），语义与 Lombok 版一致 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB */
    public Integer getPageNum() {
        return pageNum;
    }

    /** 显式 getter（语义与 Lombok 版一致） */
    public Integer getPageSize() {
        return pageSize;
    }

    /**
     * 钳制非法分页参数：pageNum<1 或空值归 1，pageSize<1 或空值归 10、上限 200，
     * 防止负 offset 导致 SQL 语法错误、超大 pageSize 拉取全表。
     */
    public void setPageNum(Integer pageNum) {
        this.pageNum = (pageNum == null || pageNum < 1) ? 1 : pageNum;
    }

    public void setPageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            this.pageSize = 10;
        } else {
            this.pageSize = Math.min(pageSize, 200);
        }
    }
}
