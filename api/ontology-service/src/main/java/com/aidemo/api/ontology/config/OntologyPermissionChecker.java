package com.aidemo.api.ontology.config;

import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 本体服务管理面按钮级权限校验器（参照 admin-api ButtonPermissionChecker）。
 * <p>基于 TenantContext 中由共享 Redis 实时读取的 permCodes/roles 进行校验（不信任客户端头）：</p>
 * <ul>
 *   <li>{@link #PERM_MODEL_EDIT} (`ontology:model:edit`)：本体类、属性、关系及反向草稿写操作</li>
 *   <li>{@link #PERM_BINDING_MANAGE} (`ontology:binding:manage`)：数据/知识/动作三绑定写操作与漂移检测</li>
 *   <li>{@link #PERM_SNAPSHOT_PUBLISH} (`ontology:snapshot:publish`)：本体版本快照发布与回滚</li>
 *   <li>{@link #PERM_ACTION_APPROVE} (`ontology:action:approve`)：高危本体动作审批票据批准</li>
 * </ul>
 */
@Slf4j
@Component
public class OntologyPermissionChecker {

    public static final String PERM_MODEL_EDIT = "ontology:model:edit";
    public static final String PERM_BINDING_MANAGE = "ontology:binding:manage";
    public static final String PERM_SNAPSHOT_PUBLISH = "ontology:snapshot:publish";
    public static final String PERM_ACTION_APPROVE = "ontology:action:approve";

    public void require(String permCode) {
        TenantContext.Ctx ctx = TenantContext.require();
        Set<String> perms = ctx.aclRoles();
        if (perms != null && (perms.contains(permCode)
                || perms.contains("SUPER_ADMIN")
                || perms.contains("ADMIN"))) {
            return;
        }
        log.warn("【Ontology RBAC】越权拦截: tenantId={}, userId={}, required={}",
                ctx.tenantId(), ctx.userId(), permCode);
        throw new BusinessException(403, "缺少管理操作权限: " + permCode);
    }
}
