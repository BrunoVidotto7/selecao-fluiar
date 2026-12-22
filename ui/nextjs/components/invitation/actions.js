'use server';
import { actionResult, apiRequest, authenticatedSession, invalidResponse } from '@/lib/api.server';
import { isLinkToken } from '@/lib/route-input';
import { setSession } from '@/lib/session.server';
import { invalidInput, isPlainObject } from '@/lib/action-input.server';

export async function acceptInvitation(token, input) {
  return actionResult(async () => {
    if (!isLinkToken(token) || !isPlainObject(input)
        || Object.keys(input).length !== 1 || typeof input.password !== 'string') {
      throw invalidInput();
    }
    const response = await apiRequest(`/api/auth/invitations/${token}/acceptance`, {
      method: 'POST', auth: 'public', body: { password: input.password },
    });
    const session = authenticatedSession(response);
    if (session.user.role !== 'CLIENT') throw invalidResponse();
    await setSession(session, { persistent: false });
    return session.user;
  });
}
