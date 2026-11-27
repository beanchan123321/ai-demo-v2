export const APPROVAL_STATUS_MAP = {
  DRAFT: { label: '草稿', tag: 'info' },
  PENDING: { label: '待审批', tag: 'warning' },
  APPROVED: { label: '已通过', tag: 'success' },
  REJECTED: { label: '已驳回', tag: 'danger' }
};

export const APPROVAL_ACTION_MAP = {
  SUBMIT: { label: '提交审批', tag: 'primary' },
  APPROVE: { label: '审批通过', tag: 'success' },
  REJECT: { label: '审批驳回', tag: 'danger' }
};

export const statusMeta = (status) => APPROVAL_STATUS_MAP[status] || { label: status || '-', tag: 'info' };

export const statusLabel = (status) => statusMeta(status).label;

export const actionMeta = (action) => APPROVAL_ACTION_MAP[action] || { label: action || '-', tag: 'info' };

export const isEditableStatus = (status) => status === 'DRAFT' || status === 'REJECTED';

export const isDocMutableStatus = (status) => status !== 'PENDING';

export const DATA_TYPES = ['STRING', 'INT', 'DECIMAL', 'BOOLEAN', 'DATE', 'DATETIME', 'ENUM'];
