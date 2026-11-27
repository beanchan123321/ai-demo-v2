export const APPROVAL_STATUS_MAP = {
  DRAFT: { label: '草稿', tag: 'info' },
  PENDING: { label: '待审批', tag: 'warning' },
  APPROVED: { label: '已通过', tag: 'success' },
  REJECTED: { label: '已驳回', tag: 'danger' }
};

export const statusMeta = (status) => APPROVAL_STATUS_MAP[status] || { label: status || '-', tag: 'info' };

export const isEditableStatus = (status) => status === 'DRAFT' || status === 'REJECTED';

export const DATA_TYPES = ['STRING', 'INT', 'DECIMAL', 'BOOLEAN', 'DATE', 'DATETIME', 'ENUM'];
