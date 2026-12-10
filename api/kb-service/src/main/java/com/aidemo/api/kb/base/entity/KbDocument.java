package com.aidemo.api.kb.base.entity;

import com.aidemo.api.kb.common.BaseEntity;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbDocument extends BaseEntity {
    private Long kbId;
    private Long categoryId;
    private Long deptId;
    private String shareType;
    private String aclMode;
    private String aclDeptIds;
    private String title;
    private String tags;
    private String bizEntity;
    private String topicKey;
    private String scopeKey;
    private String fileUrl;
    private String fileType;
    private String fileHash;
    private Long simhash;
    private String contentText;
    private String approvalStatus;
    private String syncStatus;
    private Integer retryCount;
    private String errorMsg;
    private Integer docVersion;
    private java.time.LocalDateTime effectiveDate;
    private Long supersededBy;
    private java.time.LocalDateTime effectiveUntil;
    private String lifecycleStatus;
    private String docStatus;
    private String orgScope;
    private String visibleRoles;
    private String permBucketHash;
    private Double authorityScore;
    private String embeddingModelVersion;
    private String contentDensity;
    private String summaryZh;
    private String graphStatus;
    private String wikiStatus;
    private String wikiErrorMsg;
    private Integer wikiRetryCount;

    /** 展示用所属组织名称（非数据库列；本类非 Serializable，无需 transient）。 */
    private String deptName;
    /** 展示用分享组织ID列表（非数据库列）。 */
    private java.util.List<Long> aclDeptIdList;
    /** 当前用户是否可修改/删除/审批（本人或同单位，非数据库列；本类非 Serializable，无需 transient）。 */
    private Boolean writable;
}
