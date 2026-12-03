package com.aidemo.api.kb.common.approval;

/** 可被审批的业务对象适配器（DOC / ONTOLOGY 各一个实现），让审批服务不依赖具体领域。 */
public interface ApprovalTarget {

    BizType bizType();

    /** 读取当前状态；对象不存在（或不属于该租户）抛 404 业务异常。 */
    ApprovalStatus currentStatus(long tenantId, long bizId);

    /** 校验当前操作人是否有权提交/审批（默认放行，DOC 实现限制为本单位）。 */
    default void assertOperable(long tenantId, long bizId) {
    }

    /** 校验当前操作人是否有权查看审批记录（默认放行，DOC 实现按文档可读性校验）。 */
    default void assertReadable(long tenantId, long bizId) {
    }

    /** 乐观更新：仅当库内状态仍为 from 时置为 to，返回是否更新成功。 */
    boolean casStatus(long tenantId, long bizId, ApprovalStatus from, ApprovalStatus to, long operatorId);
}
