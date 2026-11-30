// P2 配置校验：@Validated + 会话上限/休眠天数 @Min/@Max，绑定越界 fail-fast
// SEC-011/SEC-014/SEC-015/SEC-016：admin-api 模块级安全开关配置（角色互斥矩阵/高危操作双因素/并发会话上限/账号休眠）；common 的 SecurityProperties 属公共库不便扩列，本类承接 admin-api 专属新增项，同前缀 aidemo.security 绑定互不干扰
package com.aidemo.api.admin.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * admin-api 模块级安全配置属性（前缀 aidemo.security，与 common SecurityProperties 同前缀共存）。
 *
 * <p>common 的 {@code SecurityProperties} 已占用该前缀且属公共库（不在本任务可改范围），
 * 新增 admin-api 专属安全开关在此承接：同一配置树对多个 @ConfigurationProperties 绑定互不影响，
 * Nacos 中按扁平 key（如 aidemo.security.role-mutex-groups）配置即可。</p>
 *
 * <p>注意：@ConfigurationProperties 不随 Nacos 运行期热刷新 rebind，改开关需重启 admin-api。</p>
 */
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定，字段构造后仍会被赋值，加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Validated
@ConfigurationProperties(prefix = "aidemo.security")
public class AdminSecurityProperties {

    /**
     * 【SEC-011】角色互斥组（三权分立 COD-AUTH-07/PRJ-AZL-03/04）。
     * <p>每组形如 "CODE_A,CODE_B"（角色 role_code，逗号分隔），同组角色不可共存于同一用户。
     * 默认按 init.sql 种子的三权分立内置角色写死 系统管理员↔数据审计员 互斥
     * （role_code 见 mysql/init/init.sql：SYS_ADMIN id=6 / DATA_AUDITOR id=7；
     * SUPER_ADMIN(1)/USER(4)/BUSINESS_USER(5) 不参与互斥）。</p>
     * <p> 书写形式（fail-fast：解析后组内 &lt;2 码直接启动失败，不再静默丢弃）：
     * <ul>
     *   <li>YAML 列表（推荐，本文件在 Nacos 的标准形态）：每项一条引号包裹的逗号组，
     *       {@code role-mutex-groups: ["SYS_ADMIN,DATA_AUDITOR", "A,B"]}；</li>
     *   <li>扁平 key（k26 覆盖段点号 key）：逗号会被 Spring 宽松绑定按列表拆散，必须用分号作组内分隔，
     *       {@code aidemo.security.role-mutex-groups=SYS_ADMIN;DATA_AUDITOR}；
     *       多组可写 {@code aidemo.security.role-mutex-groups[0]=SYS_ADMIN;DATA_AUDITOR} 等。</li>
     * </ul></p>
     * <p>扩展后重启 admin-api 生效。超管角色（roleId=1）的既有代码级保护红线不受本矩阵影响。</p>
     */
    private List<String> roleMutexGroups = List.of("SYS_ADMIN,DATA_AUDITOR");

    /**
     * 【SEC-016】高危操作 step-up 双因素鉴别开关（COD-AUTH-06/PRJ-AZL-05）。
     * true 时：已绑定 TOTP 的操作人执行重置他人密码/删除用户/角色改绑必须携带有效动态码；
     * 未绑定 TOTP 的操作人放行并告警（渐进式强制，避免锁死未开 TOTP 的存量管理员）。
     */
    private boolean stepupRequired = true;

    /**
     * 【SEC-014】单用户并发会话上限（Refresh Token 会话数）。0 = 不限制（默认，保持现状）。
     * &gt;0 时登录成功后按会话注册时间裁剪最旧会话（吊销被裁剪会话的 Refresh Token）。
     */
    @Min(0)
    @Max(100000)
    private int maxSessionsPerUser = 0;

    /**
     * 【SEC-015】账号休眠自动禁用开关。默认 false（26 演示环境不受影响，启用属部署决策）。
     */
    private boolean dormancyEnabled = false;

    /**
     * 【SEC-015】休眠判定天数：last_login_time 超过该天数且 status=1 的账号置为禁用。
     */
    @Min(1)
    private int dormantDays = 90;
}
