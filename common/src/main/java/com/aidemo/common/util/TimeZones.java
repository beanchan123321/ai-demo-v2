//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB - 新增项目统一时区常量：Sonar S8688 要求 .now() 显式传 ZoneId；本工程全容器固定 TZ=Asia/Shanghai（无跨时区输入），统一引用此常量既显式又集中管理
package com.aidemo.common.util;

import java.time.ZoneId;

/**
 * 项目统一时区常量。
 *
 * <p>本工程全部部署容器固定 {@code TZ=Asia/Shanghai}（见部署规范），业务时间一律为单一时区墙钟；
 * 业务代码中 {@code LocalDateTime.now()} 等取时调用必须显式传入 {@link #CN}，
 * 既满足 SonarQube S8688（时间取值须显式时区），也避免对宿主/容器时区配置的隐式依赖。</p>
 */
public final class TimeZones {

    /** 项目统一业务时区（部署容器固定 TZ=Asia/Shanghai） */
    public static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private TimeZones() {
    }
}
