import 'server-only';
import { ApiError, apiRequest, invalidResponse } from './api.server';

const HTTP_BAD_REQUEST = 400;
export const INVALID_LINK_DETAIL = 'Este link expirou ou já foi usado. Peça um novo.';

/** Public data behind an invitation or reset link; null when the link expired or was already used. */
export async function readLinkInfo(path, requiredFields) {
  let info;
  try {
    info = await apiRequest(path, { auth: 'public' });
  } catch (error) {
    if (error instanceof ApiError && error.status === HTTP_BAD_REQUEST && error.detail === INVALID_LINK_DETAIL) return null;
    throw error;
  }
  if (requiredFields.some((field) => typeof info?.[field] !== 'string' || !info[field].trim())) throw invalidResponse();
  return info;
}
