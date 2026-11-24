// 首页概览聚合服务
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.vo.OverviewVO;

/**
 * 首页概览聚合服务。
 */
public interface OverviewService {

    /** 聚合 KPI 与已发布驾驶舱；单项失败降级为 0/空，不整体失败 */
    OverviewVO overview();
}
