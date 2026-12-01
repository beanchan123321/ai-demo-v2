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
    private String title;
    private String fileUrl;
    private String fileType;
    private String fileHash;
    private String approvalStatus;
    private String syncStatus;
    private Integer retryCount;
    private String errorMsg;
    private Integer docVersion;
    private Long supersededBy;
    private java.time.LocalDateTime effectiveUntil;
    private String lifecycleStatus;

    /** 展示用所属组织名称（非数据库列；本类非 Serializable，无需 transient）。 */
    private String deptName;
    /** 当前用户是否可修改/删除（本人或同单位，非数据库列；本类非 Serializable，无需 transient）。 */
    private Boolean writable;
}
