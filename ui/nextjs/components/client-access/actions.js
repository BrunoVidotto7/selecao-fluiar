'use server';
import { revalidatePath } from 'next/cache';
import { actionResult, apiRequest } from '@/lib/api.server';
import { requireIds } from '@/lib/action-input.server';

export async function inviteClient(clientId) {
  return actionResult(async () => {
    requireIds(clientId);
    const invitation = await apiRequest(`/api/clients/${clientId}/invitations`, { method: 'POST' });
    revalidatePath(`/perfis/${clientId}`);
    return invitation;
  });
}

export async function revokeClientInvitation(clientId, invitationId) {
  return actionResult(async () => {
    requireIds(clientId);
    requireIds(invitationId);
    await apiRequest(`/api/clients/${clientId}/invitations/${invitationId}`, { method: 'DELETE' });
    revalidatePath(`/perfis/${clientId}`);
  });
}
