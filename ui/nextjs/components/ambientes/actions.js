'use server';
import { actionResult, apiRequest } from '@/lib/api.server';
import { isUuid } from '@/lib/route-input';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';
import { invalidInput, isPlainObject, requireIds } from '@/lib/action-input.server';

function roomBody(input) {
  if (!isPlainObject(input) || typeof input.name !== 'string') {
    throw invalidInput();
  }
  return { name: input.name };
}

/** @param {string} listId @param {{ name: string }} input @returns {Promise<import('@/lib/api.server').ActionResult<import('../listas/queries.server').RoomResponse>>} */
export async function createRoom(listId, input) {
  return actionResult(async () => {
    requireIds(listId);
    const body = roomBody(input);
    const room = await apiRequest(`/api/lists/${listId}/rooms`, { method: 'POST', body });
    revalidateWorkspaceData();
    return room;
  });
}

/** @param {string} roomId @param {{ name: string }} input @returns {Promise<import('@/lib/api.server').ActionResult<import('../listas/queries.server').RoomResponse>>} */
export async function renameRoom(roomId, input) {
  return actionResult(async () => {
    requireIds(roomId);
    const body = roomBody(input);
    const room = await apiRequest(`/api/rooms/${roomId}`, { method: 'PUT', body });
    revalidateWorkspaceData();
    return room;
  });
}

/** @param {string} roomId @returns {Promise<import('@/lib/api.server').ActionResult<undefined>>} */
export async function deleteRoom(roomId) {
  return actionResult(async () => {
    requireIds(roomId);
    await apiRequest(`/api/rooms/${roomId}`, { method: 'DELETE' });
    revalidateWorkspaceData();
  });
}

/** @param {string} listId @param {string[]} roomIds @returns {Promise<import('@/lib/api.server').ActionResult<import('../listas/queries.server').RoomResponse[]>>} */
export async function reorderRooms(listId, roomIds) {
  return actionResult(async () => {
    requireIds(listId);
    if (!Array.isArray(roomIds) || !roomIds.length || !Array.from(roomIds).every(isUuid)
        || new Set(roomIds.map((id) => id.toLowerCase())).size !== roomIds.length) {
      throw invalidInput();
    }
    const rooms = await apiRequest(`/api/lists/${listId}/room-order`, { method: 'PUT', body: { roomIds } });
    revalidateWorkspaceData();
    return rooms;
  });
}
