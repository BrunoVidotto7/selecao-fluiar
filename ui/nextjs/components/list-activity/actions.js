'use server';
import { actionResult, apiRequest } from '@/lib/api.server';
import { requireIds } from '@/lib/action-input.server';

export async function recordAdminListActivity(listId) {
  return actionResult(async () => {
    requireIds(listId);
    await apiRequest(`/api/lists/${listId}/activity`, { method: 'POST' });
  });
}

export async function recordClientListActivity(listId) {
  return actionResult(async () => {
    requireIds(listId);
    await apiRequest(`/api/client/lists/${listId}/activity`, { method: 'POST' });
  });
}
