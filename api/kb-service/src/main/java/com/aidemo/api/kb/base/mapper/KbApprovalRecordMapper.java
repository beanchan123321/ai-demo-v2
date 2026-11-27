package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 审批记录只追加，不提供更新/删除。 */
public interface KbApprovalRecordMapper {

    @Insert("""
            INSERT INTO kb_approval_record (id, tenant_id, biz_type, biz_id, action, from_status, to_status,
                   operator_id, operator_name, comment, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{bizType}, #{bizId}, #{action}, #{fromStatus}, #{toStatus},
                   #{operatorId}, #{operatorName}, #{comment}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbApprovalRecord e);

    @Select("""
            SELECT * FROM kb_approval_record
            WHERE tenant_id = #{tenantId} AND biz_type = #{bizType} AND biz_id = #{bizId} AND deleted = 0
            ORDER BY created_at, id
            """)
    List<KbApprovalRecord> selectByBiz(@Param("tenantId") long tenantId, @Param("bizType") String bizType,
                                       @Param("bizId") long bizId);
}