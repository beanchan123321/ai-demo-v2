package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class KbBase extends BaseEntity {
    private String name;
    private String description;
    private String aclRoles;
    private String aclDeptIds;
    private String aclUserIds;
    private String securityLevel;
    private Boolean autoPublishWiki;
    private Integer ragChunkSize;
    private Integer ragChunkOverlap;
    private Integer ragTopK;
    private Double ragVectorWeight;
    private Double ragBm25Weight;
    private Boolean ragRerankEnabled;
    private Double ragRerankThreshold;
    private String ragModelLogicCode;

    /** 前端回显/编辑用的组织 ID 列表（非数据库列；本类非 Serializable，无需 transient）。 */
    private List<Long> aclDeptIdList;
    /** 前端回显/编辑用的用户 ID 列表（非数据库列；本类非 Serializable，无需 transient）。 */
    private List<Long> aclUserIdList;
}
