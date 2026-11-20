//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1948：泛型 records 字段标 transient（全仓无 JDK 序列化，Redis/HTTP 均走 JSON，getter 序列化不受影响）
package com.aidemo.common.result;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 分页响应结果类
 * @param <T> 数据类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 总记录数
     */
    private Long total;

    /**
     * 当前页码
     */
    private Integer pageNum;

    /**
     * 每页数量
     */
    private Integer pageSize;

    /**
     * 总页数
     */
    private Integer totalPages;

    /**
     * 数据列表。transient 仅针对 JDK 序列化（S1948：泛型 T 无法保证可序列化）；
     * JSON 链路走 getter，序列化结果不变，全仓亦无 JDK 序列化使用方
     */
    private transient List<T> records;

    /**
     * 构建分页结果
     */
    public static <T> PageResult<T> of(List<T> records, Long total, Integer pageNum, Integer pageSize) {
        PageResult<T> pageResult = new PageResult<>();
        pageResult.setRecords(records);
        pageResult.setTotal(total);
        pageResult.setPageNum(pageNum);
        pageResult.setPageSize(pageSize);
        pageResult.setTotalPages((int) Math.ceil((double) total / pageSize));
        return pageResult;
    }
}
