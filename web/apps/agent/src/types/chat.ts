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
