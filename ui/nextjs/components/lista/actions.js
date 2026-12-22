'use server';
import { actionResult, apiRequest } from '@/lib/api.server';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';
import { invalidInput, requireIds } from '@/lib/action-input.server';
import { isUuid } from '@/lib/route-input';

/** @param {string} listId @returns {Promise<import('@/lib/api.server').ActionResult<{ shareToken: string }>>} */
export async function rotateShareToken(listId) {
  return actionResult(async () => {
    requireIds(listId);
    const response = await apiRequest(`/api/lists/${listId}/share-token`, { method: 'POST' });
    revalidateWorkspaceData();
    return response;
  });
}

/** @param {string} listId @param {string[]} clientIds @returns {Promise<import('@/lib/api.server').ActionResult<undefined>>} */
export async function sendListByEmail(listId, clientIds) {
  return actionResult(async () => {
    requireIds(listId);
    if (!Array.isArray(clientIds) || !clientIds.every(isUuid)) throw invalidInput();
    return apiRequest(`/api/lists/${listId}/share-email`, { method: 'POST', body: { clientIds } });
  });
}
