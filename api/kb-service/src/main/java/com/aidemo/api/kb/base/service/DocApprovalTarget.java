package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.ApprovalTarget;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.org.OrgScopeService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class DocApprovalTarget implements ApprovalTarget {

    private final KbDocumentMapper documentMapper;
    private OrgScopeService orgScopeService;

    public DocApprovalTarget(KbDocumentMapper documentMapper) {
        this.documentMapper = documentMapper;
    }

    @Autowired(required = false)
    public void setOrgScopeService(OrgScopeService orgScopeService) {
        this.orgScopeService = orgScopeService;
    }

    @Override
    public BizType bizType() {
        return BizType.DOC;
    }

    @Override
    public ApprovalStatus currentStatus(long tenantId, long bizId) {
        return ApprovalStatus.of(Checks.found(documentMapper.selectApprovalStatus(tenantId, bizId), "文档"));
    }

    @Override
    public void assertOperable(long tenantId, long bizId) {
        if (orgScopeService == null || TenantContext.get() == null) {
            return;
        }
        KbDocument doc = Checks.found(documentMapper.selectById(tenantId, bizId), "文档");
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        if (!orgScopeService.isDocWritable(doc, scope)) {
            throw new BusinessException(403, "无权提交或审批该文档（仅限本单位操作，其他单位只读）");
        }
    }

    @Override
    public void assertReadable(long tenantId, long bizId) {
        if (orgScopeService == null || TenantContext.get() == null) {
            return;
        }
        KbDocument doc = Checks.found(documentMapper.selectById(tenantId, bizId), "文档");
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        if (!orgScopeService.isDocReadable(doc, scope)) {
            throw new BusinessException(403, "无权查看该文档审批记录");
        }
    }

    @Override
    public boolean casStatus(long tenantId, long bizId, ApprovalStatus from, ApprovalStatus to, long operatorId) {
        return documentMapper.casApprovalStatus(tenantId, bizId, from.name(), to.name(), operatorId) == 1;
    }
}
