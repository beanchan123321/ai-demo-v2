//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：RoleMutexPolicy 构造器拆出 parseGroupSpec（语义不变）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：①接受分号作为组内分隔（兼容 Spring 扁平 key 逗号被宽松绑定拆散的问题）②组内 <2 个角色码的畸形配置 log.warn + 抛 IllegalArgumentException（fail-fast，不再静默丢弃）（COD-AUTH-07）
package com.aidemo.api.admin.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 【SEC-011】角色互斥策略（三权分立 COD-AUTH-07/PRJ-AZL-03/04）。
 *
 * <p>解析 {@code aidemo.security.role-mutex-groups}（角色码不区分大小写），判定一个角色码集合内
 * 是否出现同组 ≥2 个互斥角色。</p>
 *
 * <p><b>【2026-11-15 FIX】分隔符与 fail-fast 规则</b>：每条配置项为<b>一个互斥组</b>，组内角色码用
 * <b>逗号或分号</b>分隔（分号作组内分隔，专治 Spring 宽松绑定把扁平 key 的逗号串按列表拆散的问题）：
 * <ul>
 *   <li>旧式兼容：{@code "SYS_ADMIN,DATA_AUDITOR"}（YAML 列表逐项引号书写）整条视为单个互斥组，行为与旧版一致；</li>
 *   <li>新式（扁平 key）：{@code aidemo.security.role-mutex-groups=SYS_ADMIN;DATA_AUDITOR} 绑定为单条
 *       "SYS_ADMIN;DATA_AUDITOR"，分号与逗号同义拆码，得同一互斥组；</li>
 *   <li>多组配置：YAML 列表逐项（- "A,B"）或扁平索引 key（role-mutex-groups[0]=A;B、[1]=C;D）。</li>
 *   <li>fail-fast：解析后组内角色码 &lt;2 个（含 Spring 宽松绑定把扁平 key 的逗号串拆成多条单码
 *       "SYS_ADMIN"/"DATA_AUDITOR" 的情形）时 log.warn 并抛 {@link IllegalArgumentException}，
 *       阻断启动——互斥矩阵静默失效等于三权分立红线失效，必须显式失败。</li>
 * </ul></p>
 *
 * <p>纯逻辑类，无 Spring 依赖；互斥组来自 {@code AdminSecurityProperties#getRoleMutexGroups()}。
 * 默认组（代码内置）= 系统管理员(SYS_ADMIN)↔数据审计员(DATA_AUDITOR)，与 mysql/init/init.sql
 * 种子的内置三权分立角色一一对应。</p>
 */
public class RoleMutexPolicy {

    private static final Logger LOG = LoggerFactory.getLogger(RoleMutexPolicy.class);

    /** 每个互斥组内的角色码集合（大写归一） */
    private final List<Set<String>> groups;
    /** 原始组定义（用于日志与异常信息定位，不外发前端） */
    private final List<String> groupSpecs;

    public RoleMutexPolicy(List<String> groupSpecs) {
        List<Set<String>> parsed = new ArrayList<>();
        List<String> specs = new ArrayList<>();
        if (groupSpecs != null) {
            for (String spec : groupSpecs) {
                if (spec == null || spec.isBlank()) {
                    continue;
                }
                // 每条配置 = 一个互斥组；组内角色码逗号或分号分隔（2026-11-15 FIX：分号兼容扁平 key 形态）
                //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：单组解析提取为 parseGroupSpec（fail-fast 语义不变）
                parsed.add(parseGroupSpec(spec));
                specs.add(spec.trim());
            }
        }
        this.groups = List.copyOf(parsed);
        this.groupSpecs = List.copyOf(specs);
    }

    /**
     * 解析单条互斥组配置（大写归一）；组内有效角色码少于 2 个时 fail-fast 抛出（拒绝静默忽略）。
     */
    private Set<String> parseGroupSpec(String spec) {
        Set<String> codes = new LinkedHashSet<>();
        for (String code : spec.split("[,;]")) {
            String normalized = code.trim().toUpperCase();
            if (!normalized.isEmpty()) {
                codes.add(normalized);
            }
        }
        if (codes.size() < 2) {
            // fail-fast：单码组在旧实现里被静默丢弃（互斥矩阵空转），必须显式失败
            LOG.warn("【SEC-011】role-mutex-groups 配置非法：互斥组 [{}] 内角色码少于 2 个，"
                            + "拒绝静默忽略。组内角色码用逗号或分号分隔；Spring 扁平 key 下逗号串"
                            + "会被宽松绑定按列表拆成多条单码配置，请改用分号形式（如 aidemo.security.role-mutex-groups=SYS_ADMIN;DATA_AUDITOR）"
                            + "或 YAML 列表逐项引号书写（如 - \"SYS_ADMIN,DATA_AUDITOR\"）",
                    spec.trim());
            throw new IllegalArgumentException(
                    "aidemo.security.role-mutex-groups 配置非法：互斥组 [" + spec.trim()
                            + "] 内角色码少于 2 个（组内逗号/分号分隔；扁平 key 请用分号形式，"
                            + "如 SYS_ADMIN;DATA_AUDITOR）");
        }
        return codes;
    }

    /**
     * 判定角色码集合是否命中互斥组。
     *
     * @param roleCodes 角色 role_code 集合（大小写不敏感）
     * @return 命中的互斥组原始定义（如 "SYS_ADMIN,DATA_AUDITOR"）；无冲突返回 null
     */
    public String findConflictingGroup(Collection<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty() || groups.isEmpty()) {
            return null;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String code : roleCodes) {
            if (code != null && !code.isBlank()) {
                normalized.add(code.trim().toUpperCase());
            }
        }
        if (normalized.size() < 2) {
            return null;
        }
        for (int i = 0; i < groups.size(); i++) {
            // 同组内出现 >=2 个不同角色码即冲突
            long hits = groups.get(i).stream().filter(normalized::contains).count();
            if (hits >= 2) {
                return groupSpecs.get(i);
            }
        }
        return null;
    }

    /** 已生效的互斥组定义（日志/测试断言用） */
    public List<String> getGroupSpecs() {
        return groupSpecs;
    }
}
