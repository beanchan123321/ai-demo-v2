package com.aidemo.common.util;

/**
 * 【等保2.0 B3-3】分页参数统一钳制。
 *
 * <p>分页接口若不设上限，存在两类问题：
 * <ol>
 *   <li>{@code pageSize} 无上限：一次请求即可拉全表，放大数据库压力与内存/带宽消耗，
 *       含 PII 的列表还可被当作批量导出通道；</li>
 *   <li>{@code pageNum} 过大：{@code (pageNum - 1) * pageSize} 以 int 计算会溢出成负数 offset，
 *       进而生成非法的 LIMIT/OFFSET SQL。</li>
 * </ol>
 *
 * <p>调用方一律先经本类归一化再拼 SQL，避免各服务各写一套阈值。
 */
public final class PageBounds {

    /** 单页最大条数：500 条足够页面展示，又能挡住"一次拉全表" */
    public static final int MAX_PAGE_SIZE = 500;

    /** 最大页码：配合 500 条/页约为 5000 万行，超出部分无实际查看价值 */
    public static final int MAX_PAGE_NUM = 100_000;

    /** 未传 pageNum 时的页码 */
    public static final int DEFAULT_PAGE_NUM = 1;

    /** 未传 pageSize 时的条数 */
    public static final int DEFAULT_PAGE_SIZE = 10;

    private PageBounds() {
    }

    /** 页码归一化：null/小于 1 归 1，超过上限截断 */
    public static int safePageNum(Integer pageNum) {
        if (pageNum == null || pageNum < 1) {
            return DEFAULT_PAGE_NUM;
        }
        return Math.min(pageNum, MAX_PAGE_NUM);
    }

    /** 每页条数归一化：null/小于 1 用默认值，超过上限截断 */
    public static int safePageSize(Integer pageSize) {
        return safePageSize(pageSize, DEFAULT_PAGE_SIZE);
    }

    /** 每页条数归一化（自定义默认值） */
    public static int safePageSize(Integer pageSize, int defaultSize) {
        if (pageSize == null || pageSize < 1) {
            return defaultSize;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    /** offset 用 long 计算后饱和到 int 上限，任何输入都不会产生负数 */
    public static int safeOffset(int pageNum, int pageSize) {
        long offset = (long) (pageNum - 1) * pageSize;
        return (int) Math.min(offset, Integer.MAX_VALUE);
    }
}
