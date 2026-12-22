'use server';
import { revalidatePath } from 'next/cache';
import { actionResult, apiRequest } from '@/lib/api.server';
import { isUuid } from '@/lib/route-input';
import { invalidInput } from '@/lib/action-input.server';

export async function markClientChangesRead(listId, observedRevision) {
  return actionResult(async () => {
    if (!isUuid(listId) || !Number.isSafeInteger(observedRevision) || observedRevision < 0) {
      throw invalidInput();
    }
    await apiRequest(`/api/lists/${listId}/client-changes/read`, { method: 'POST', body: { observedRevision } });
    revalidatePath('/dashboard');
  });
}
