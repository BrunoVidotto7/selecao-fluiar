'use server';
import { actionResult, ApiError, apiRequest } from '@/lib/api.server';
import { isUuid } from '@/lib/route-input';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';

const HTTP_BAD_REQUEST = 400;
const INVALID_INPUT_DETAIL = 'Revise os dados enviados.';

/** @param {string} listId @returns {Promise<import('@/lib/api.server').ActionResult<{ shareToken: string }>>} */
export async function rotateShareToken(listId) {
  return actionResult(async () => {
    if (!isUuid(listId)) throw new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);
    const response = await apiRequest(`/api/lists/${listId}/share-token`, { method: 'POST' });
    revalidateWorkspaceData();
    return response;
  });
}

/** @param {string} listId @param {string[]} clientIds @returns {Promise<import('@/lib/api.server').ActionResult<undefined>>} */
export async function sendListByEmail(listId, clientIds) {
  return actionResult(async () => {
    if (!isUuid(listId) || !Array.isArray(clientIds) || !clientIds.every(isUuid)) {
      throw new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);
    }
    return apiRequest(`/api/lists/${listId}/share-email`, { method: 'POST', body: { clientIds } });
  });
}
