export type ResponseType = 'ANSWER' | 'CLARIFY' | 'CONFIRM_REQUIRED';

export interface ClarifyOption {
  id: string;
  label: string;
  actionCode?: string | null;
  targetAgent?: string | null;
  slots?: Record<string, unknown> | null;
}

export interface ActionPayload {
  options?: ClarifyOption[] | null;
  actionCode?: string | null;
  actionName?: string | null;
  target?: string | null;
  params?: Record<string, unknown> | null;
  impact?: string | null;
  /** 后端下发的确认回传文本，与识别词表同源 */
  confirmReplyToken?: string | null;
  /** 后端下发的取消回传文本，与识别词表同源 */
  cancelReplyToken?: string | null;
  /** 确认卡按钮文案 */
  confirmButtonLabel?: string | null;
  /** 确认卡取消按钮文案 */
  cancelButtonLabel?: string | null;
}

export interface SupplementEntry {
  id: string;
  text: string;
  status: 'QUEUED_SUPPLEMENT' | 'APPLIED';
}

export interface ChatTurnMeta {
  responseType: ResponseType;
  actionPayload: ActionPayload | null;
}

export function normalizeResponseType(raw?: string | null): ResponseType {
  if (raw === 'CLARIFY' || raw === 'CONFIRM_REQUIRED') {
    return raw;
  }
  return 'ANSWER';
}
