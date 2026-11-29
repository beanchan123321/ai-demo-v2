// by [GLM] ZR
package com.aidemo.api.warehouse.service;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
/**
 * 开放接口发布参数准入校验。
 *
 * <p>开放接口（{@code /publish-api/open}）免登录调用，{@code queryOpen} 构造的预览请求不携带
 * 用户上下文，{@code source=system} 且系统键依赖登录人的参数必然抛
 * “参数 xxx 需要用户上下文（系统注入），但当前请求未携带用户身份”。因此这类数据集不允许发布，
 * 发布、编辑、启用三处入口统一走本组件判定：
 * <ul>
 *   <li>发布：任一命中参数即拒绝；</li>
 *   <li>编辑已启用接口的数据集：只有新增/变更出命中参数才拒绝，历史遗留坏参数不阻断无关编辑；</li>
 *   <li>重新启用接口：任一命中参数即拒绝。</li>
 * </ul>
 *
 * <p>{@code NOW}/{@code TODAY} 只取系统时间、不依赖用户，{@code editor} 作用域运行时取运行值或默认值，
 * 均不触发用户上下文校验，允许发布。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublishedApiParamGuard {
    /** 依赖登录用户上下文的系统注入键 */
    private static final Set<String> USER_CONTEXT_SYSTEM_KEYS =
            Set.of("CURRENT_USER_ID", "CURRENT_USER_NAME", "CURRENT_USER_DEPT", "CURRENT_DEPT_AND_CHILDREN");
    private static final String BLOCKED_REASON_PREFIX =
            "该数据集存在依赖登录用户上下文的系统注入参数，开放接口免登录、无用户身份，";
    private static final String BLOCKED_ADVICE =
            "处理建议：① 将参数改为「固定值」（或复制数据集，将组织/单位等条件固定后再发布）；"
                    + "② 或改由具备登录态的内部系统调用该数据集（具体接入方式请联系统一接入方）。";
    private final ObjectMapper objectMapper;
    /**
     * 发布/启用准入：命中依赖登录用户上下文的系统注入参数即拒绝。
     *
     * @param info      数据集 info JSON
     * @param datasetId 数据集 ID（仅用于服务端日志）
     * @param scene     场景名（发布/启用），用于对外文案与日志
     */
    public void assertPublishable(String info, Long datasetId, String scene) {
        List<String> blocked = findUserContextBlocked(info, datasetId);
        if (blocked.isEmpty()) {
            return;
        }
        log.warn("[publish-guard] 拒绝{}：数据集含依赖登录用户上下文的系统注入参数, datasetId={}, params={}",
                scene, datasetId, blocked);
        // 响应只给通用提示，不回显参数名/系统键（避免暴露内部定义与调用面）；明细仅落服务端日志
        throw new BusinessException(400, BLOCKED_REASON_PREFIX + scene + "后无法查询。" + BLOCKED_ADVICE);
    }
    /**
     * 编辑已启用接口的数据集：仅在本次修改新增/变更出依赖登录用户上下文的参数时拒绝。
     *
     * <p>历史遗留的坏参数（发布时校验尚未上线）不阻断改名等无关编辑，否则数据集将无法维护。
     *
     * @param oldInfo   修改前 info
     * @param newInfo   修改后 info
     * @param datasetId 数据集 ID（仅用于服务端日志）
     */
    public void assertNoNewBlockedParams(String oldInfo, String newInfo, Long datasetId) {
        List<String> before = findUserContextBlocked(oldInfo, datasetId);
        List<String> after = findUserContextBlocked(newInfo, datasetId);
        List<String> added = new ArrayList<>(after);
        added.removeAll(before);
        if (added.isEmpty()) {
            return;
        }
        log.warn("[publish-guard] 拒绝编辑：已启用开放接口的数据集新增依赖登录用户上下文的参数, "
                + "datasetId={}, added={}", datasetId, added);
        throw new BusinessException(400, BLOCKED_REASON_PREFIX
                + "已发布的开放接口将无法查询。如需修改，请先将相关参数改为「固定值」，"
                + "或删除/停用该开放接口后再编辑。");
    }
    /** 命中参数清单（{@code ${name}(systemKey)} 描述）；info 解析失败不拦截，运行期仍会给出具体参数错误 */
    public List<String> findUserContextBlocked(String info, Long datasetId) {
        if (info == null || info.isBlank()) {
            return List.of();
        }
        JsonNode params;
        try {
            JsonNode root = objectMapper.readTree(info);
            params = root == null ? null : root.get("params");
        } catch (Exception e) {
            log.warn("[publish-guard] 数据集 info 解析失败，跳过参数准入校验, datasetId={}: {}",
                    datasetId, e.getMessage());
            return List.of();
        }
        if (params == null || !params.isArray() || params.isEmpty()) {
            return List.of();
        }
        List<String> blocked = new ArrayList<>();
        for (JsonNode param : params) {
            String systemKey = isUserContextBlockedParam(param);
            if (systemKey == null) {
                continue;
            }
            blocked.add("${" + param.path("name").asText("?") + "}(" + systemKey + ")");
        }
        return blocked;
    }
    /** S1541 拆分辅助：单参数是否依赖登录用户上下文，命中返回 systemKey，未命中返回 null。 // by [GLM] CHB */
    private String isUserContextBlockedParam(JsonNode param) {
        String scope = param.path("scope").asText("global");
        String source = param.path("source").asText("fixed");
        String systemKey = param.path("systemKey").asText("");
        // editor 作用域优先取运行值/默认值，不触发系统注入；固定值来源与 NOW/TODAY 无用户依赖
        if ("editor".equals(scope) || !"system".equals(source) || !USER_CONTEXT_SYSTEM_KEYS.contains(systemKey)) {
            return null;
        }
        return systemKey;
    }
}
