package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.Checks;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KbBaseService {

    private final KbBaseMapper baseMapper;
    private final KbCategoryMapper categoryMapper;
    private final KbDocumentMapper documentMapper;
    private final SnowflakeIdGenerator idGenerator;

    public KbBaseService(KbBaseMapper baseMapper, KbCategoryMapper categoryMapper,
                         KbDocumentMapper documentMapper, SnowflakeIdGenerator idGenerator) {
        this.baseMapper = baseMapper;
        this.categoryMapper = categoryMapper;
        this.documentMapper = documentMapper;
        this.idGenerator = idGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBase create(KbBaseReq req) {
        long userId = TenantContext.userId();
        KbBase e = new KbBase();
        e.setId(idGenerator.nextId());
        e.setTenantId(TenantContext.tenantId());
        fill(e, req);
        e.setCreatedBy(userId);
        e.setUpdatedBy(userId);
        baseMapper.insert(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBase update(long id, KbBaseReq req) {
        KbBase e = get(id);
        fill(e, req);
        e.setUpdatedBy(TenantContext.userId());
        baseMapper.update(e);
        return e;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        long tenantId = TenantContext.tenantId();
        get(id);
        if (categoryMapper.countByKb(tenantId, id) > 0) {
            throw new BusinessException(409, "知识库下存在分类，禁止删除");
        }
        if (documentMapper.countByKb(tenantId, id) > 0) {
            throw new BusinessException(409, "知识库下存在文档，禁止删除");
        }
        baseMapper.softDelete(tenantId, id, TenantContext.userId());
    }

    public KbBase get(long id) {
        return Checks.found(baseMapper.selectById(TenantContext.tenantId(), id), "知识库");
    }

    public PageResult<KbBase> page(KbBaseQuery q) {
        long tenantId = TenantContext.tenantId();
        int offset = Checks.offset(q.getPageNum(), q.getPageSize());
        return PageResult.of(baseMapper.selectPage(tenantId, q.getKeyword(), offset, q.getPageSize()),
                baseMapper.count(tenantId, q.getKeyword()), q.getPageNum(), q.getPageSize());
    }

    private static void fill(KbBase e, KbBaseReq req) {
        e.setName(req.name());
        e.setDescription(req.description());
        e.setAclRoles(req.aclRoles());
    }
}
