'use server';
import { actionResult, ApiError, apiRequest } from '@/lib/api.server';
import { validateClientNotes } from '@/lib/validation';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';
import { invalidInput, requireIds } from '@/lib/action-input.server';

function productPath(listId, productId) {
  requireIds(listId, productId);
  return `/api/client/lists/${listId}/products/${productId}`;
}

export async function setClientPurchase(listId, productId, bought) {
  return actionResult(async () => {
    const path = productPath(listId, productId);
    if (typeof bought !== 'boolean') throw invalidInput();
    const product = await apiRequest(path, { method: 'PATCH', body: { bought } });
    revalidateWorkspaceData();
    return product;
  });
}

export async function saveClientNotes(listId, productId, clientNotes) {
  return actionResult(async () => {
    const path = productPath(listId, productId);
    const error = validateClientNotes(clientNotes);
    if (error) throw new ApiError(400, error, { clientNotes: error });
    const product = await apiRequest(path + '/client-notes', {
      method: 'PUT', body: { clientNotes: clientNotes?.trim() || null },
    });
    revalidateWorkspaceData();
    return product;
  });
}
