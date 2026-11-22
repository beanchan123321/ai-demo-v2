//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 行/字段权限配置补归属（等保遗留 #3）：
// 原 row/field delete 按 IdSo 直删无归属校验、save 不记录操作人；现创建记录 create_by，
// 更新/删除前 selectById 并做归属校验（创建者本人/admin/create_by 空或 "system" 历史占位放行），
// 口径与 PanelServiceImpl#assureWriteAccess 一致；越权删除/改写一律 403 零副作用。
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH 读路径 IDOR 收口：list 按创建者隔离（create_by=operator，
// 历史 NULL 行 fail-closed 隐藏——行为变更：此前全员可见全部规则）；save 落库前强制 create_by=operator
//（覆盖请求体伪造值），operator 缺失 401。
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiFieldPermission;
import com.aidemo.api.bi.entity.BiRowPermission;
import com.aidemo.api.bi.mapper.BiFieldPermissionMapper;
import com.aidemo.api.bi.mapper.BiRowPermissionMapper;
import com.aidemo.api.bi.service.PermissionService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final BiRowPermissionMapper rowPermissionMapper;
    private final BiFieldPermissionMapper fieldPermissionMapper;

    /**
     * 查询指定数据集的行级权限规则列表。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：读路径按创建者隔离——仅回传 create_by=operator 的规则；
     * 历史 create_by 为 NULL 的行对所有人隐藏（fail-closed，行为变更：此前全员可见全部规则，
     * 与写路径"仅创建者/admin 可改删"不一致的越权可见面就此收口）。operator 缺失 401。
     */
    @Override
    public List<BiRowPermission> listRowPermissions(Long datasetId, String operatorName) {
        log.info("[listRowPermissions] 查询行级权限列表, datasetId={}, operator={}", datasetId, operatorName);
        String operator = requireOperatorName(operatorName);
        List<BiRowPermission> list = rowPermissionMapper.selectByDatasetId(datasetId, operator);
        log.debug("[listRowPermissions] 查询完成, datasetId={}, 规则数={}", datasetId, list.size());
        return list;
    }

    /**
     * 保存行级权限规则（新增或更新）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB：新增记录 create_by=操作人（取网关注入头，忽略客户端伪造值）；
     * 更新前先查存量并校验归属，防止越权改写他人生成的行级过滤规则（可据此放大数据可见面）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：operator 缺失 401；落库前 create_by 强制=operator
    //（覆盖请求体伪造值）；更新分支 create_by 不可变更（updateById XML 不含该列，请求体值不落库）。
    public Long saveRowPermission(BiRowPermission entity, String operatorName) {
        log.info("[saveRowPermission] 保存行级权限, dataset={}, target={}#{}, operator={}",
                entity.getDatasetId(), entity.getTargetType(), entity.getTargetId(), operatorName);
        String operator = requireOperatorName(operatorName);
        if (entity.getId() != null) {
            BiRowPermission existing = rowPermissionMapper.selectById(entity.getId());
            if (existing == null) {
                throw new BusinessException("权限配置不存在");
            }
            assurePermissionWriteAccess(existing.getCreateBy(), operator);
            entity.setCreateBy(null); // updateById 不更新 create_by，显式置空防请求体值进入动态 SET
            rowPermissionMapper.updateById(entity);
            log.info("[saveRowPermission] 行级权限更新完成, id={}", entity.getId());
            return entity.getId();
        }
        entity.setId(IdUtil.nextId());
        if (entity.getEnabled() == null) entity.setEnabled(1);
        if (entity.getOperator() == null) entity.setOperator("=");
        entity.setCreateBy(operator);
        rowPermissionMapper.insert(entity);
        log.info("[saveRowPermission] 行级权限创建完成, id={}, createBy={}", entity.getId(), operator);
        return entity.getId();
    }

    /**
     * 删除行级权限规则。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB：原实现按 IdSo 裸删可删任意人的行级权限，
     * 现先 selectById（不存在抛"权限配置不存在"）再校验归属（创建者本人/admin/无主或 system 放行）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRowPermission(Long id, String operatorName) {
        log.info("[deleteRowPermission] 删除行级权限, id={}, operator={}", id, operatorName);
        BiRowPermission existing = rowPermissionMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("权限配置不存在");
        }
        assurePermissionWriteAccess(existing.getCreateBy(), operatorName);
        rowPermissionMapper.deleteById(id);
        log.info("[deleteRowPermission] 删除完成, id={}", id);
    }

    /**
     * 查询指定数据集的字段权限列表。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：读路径按创建者隔离（口径同 listRowPermissions）。
     */
    @Override
    public List<BiFieldPermission> listFieldPermissions(Long datasetId, String operatorName) {
        log.info("[listFieldPermissions] 查询字段权限列表, datasetId={}, operator={}", datasetId, operatorName);
        String operator = requireOperatorName(operatorName);
        List<BiFieldPermission> list = fieldPermissionMapper.selectByDatasetId(datasetId, operator);
        log.debug("[listFieldPermissions] 查询完成, datasetId={}, 规则数={}", datasetId, list.size());
        return list;
    }

    /**
     * 保存字段权限（新增或更新）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB：归属语义同 saveRowPermission。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：operator 缺失 401；create_by 落库口径同 saveRowPermission。
    public Long saveFieldPermission(BiFieldPermission entity, String operatorName) {
        log.info("[saveFieldPermission] 保存字段权限, dataset={}, field={}, target={}#{}, operator={}",
                entity.getDatasetId(), entity.getFieldName(), entity.getTargetType(), entity.getTargetId(), operatorName);
        String operator = requireOperatorName(operatorName);
        //@AI-GEN:2026-11-16 [NEW] by [GLM] CHB masked 权限必须携带脱敏规则（mask_rule 改为恒写支持清空后，防空规则落库致脱敏失效）
        if ("masked".equals(entity.getPermission())
                && (entity.getMaskRule() == null || entity.getMaskRule().isBlank())) {
            throw new BusinessException("脱敏权限必须选择脱敏规则");
        }
        if (entity.getId() != null) {
            BiFieldPermission existing = fieldPermissionMapper.selectById(entity.getId());
            if (existing == null) {
                throw new BusinessException("权限配置不存在");
            }
            assurePermissionWriteAccess(existing.getCreateBy(), operator);
            entity.setCreateBy(null); // updateById 不更新 create_by，显式置空防请求体值进入动态 SET
            fieldPermissionMapper.updateById(entity);
            log.info("[saveFieldPermission] 字段权限更新完成, id={}", entity.getId());
            return entity.getId();
        }
        entity.setId(IdUtil.nextId());
        if (entity.getPermission() == null) entity.setPermission("hidden");
        entity.setCreateBy(operator);
        fieldPermissionMapper.insert(entity);
        log.info("[saveFieldPermission] 字段权限创建完成, id={}, createBy={}", entity.getId(), operator);
        return entity.getId();
    }

    /**
     * 删除字段权限。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB：归属语义同 deleteRowPermission。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteFieldPermission(Long id, String operatorName) {
        log.info("[deleteFieldPermission] 删除字段权限, id={}, operator={}", id, operatorName);
        BiFieldPermission existing = fieldPermissionMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("权限配置不存在");
        }
        assurePermissionWriteAccess(existing.getCreateBy(), operatorName);
        fieldPermissionMapper.deleteById(id);
        log.info("[deleteFieldPermission] 删除完成, id={}", id);
    }

    /**
     * 写/读路径操作人身份强制：operatorName 缺失即 401。
     * //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH 身份口径统一
     */
    private String requireOperatorName(String operatorName) {
        if (operatorName == null || operatorName.isBlank()) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        return operatorName;
    }

    /**
     * 权限配置写操作归属校验（仿 PanelServiceImpl#assureWriteAccess 口径）：
     * 创建者本人 / admin / create_by 为空（历史无主）或 "system"（历史占位）放行，其余 403。
     * //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
     */
    private void assurePermissionWriteAccess(String createdBy, String operatorName) {
        if (createdBy == null || createdBy.isBlank() || "system".equals(createdBy)
                || createdBy.equals(operatorName) || "admin".equals(operatorName)) {
            return;
        }
        log.warn("【等保】权限配置所有权拦截: operator={}, owner={}", operatorName, createdBy);
        throw new BusinessException(403, "仅权限配置创建者可执行该操作");
    }
}
