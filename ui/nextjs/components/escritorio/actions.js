'use server';
import { actionResult, ApiError, apiRequest } from '@/lib/api.server';
import { revalidatePath } from 'next/cache';
import { isCategoryGroup } from '@/lib/category-groups';
import { isUuid } from '@/lib/route-input';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';

const HTTP_BAD_REQUEST = 400;
const INVALID_INPUT_DETAIL = 'Revise os dados enviados.';

/** @typedef {{ id: string, name: string, members: { id: string, name: string, email: string }[] }} OfficeResponse */
/** @typedef {{ id: string, email: string, expiresAt: string, createdAt: string }} InvitationResponse */
/** @typedef {{ id: string, group: 'CIVIL' | 'AMBIENTACAO', name: string, productCount: number }} CategoryResponse */
/** @typedef {{ id: string, name: string, productCount: number }} TagResponse */

function requireStringField(input, field) {
  if (!input || typeof input !== 'object' || Array.isArray(input) || typeof input[field] !== 'string') {
    throw new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);
  }
}

function requireEntityId(id) {
  if (!isUuid(id)) throw new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);
}

function requireCategoryGroup(input) {
  if (!isCategoryGroup(input.group)) throw new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);
}

function refreshOfficeCatalog() {
  revalidateWorkspaceData();
  revalidatePath('/escritorio');
}

/**
 * @param {{ name: string }} input
 * @returns {Promise<import('@/lib/api.server').ActionResult<OfficeResponse>>}
 */
export async function renameOffice(input) {
  return actionResult(async () => {
    requireStringField(input, 'name');
    const office = await apiRequest('/api/office', { method: 'PUT', body: { name: input.name } });
    revalidatePath('/(app)', 'layout');
    return office;
  });
}

/**
 * @param {{ group: 'CIVIL' | 'AMBIENTACAO', name: string }} input
 * @returns {Promise<import('@/lib/api.server').ActionResult<CategoryResponse>>}
 */
export async function createCategory(input) {
  return actionResult(async () => {
    requireStringField(input, 'name');
    requireCategoryGroup(input);
    const category = await apiRequest('/api/office/categories', { method: 'POST', body: { group: input.group, name: input.name } });
    refreshOfficeCatalog();
    return category;
  });
}

/**
 * @param {string} id
 * @param {{ name: string }} input
 * @returns {Promise<import('@/lib/api.server').ActionResult<CategoryResponse>>}
 */
export async function renameCategory(id, input) {
  return actionResult(async () => {
    requireEntityId(id);
    requireStringField(input, 'name');
    const category = await apiRequest(`/api/office/categories/${id}`, { method: 'PUT', body: { name: input.name } });
    refreshOfficeCatalog();
    return category;
  });
}

/**
 * @param {string} id
 * @returns {Promise<import('@/lib/api.server').ActionResult<null>>}
 */
export async function deleteCategory(id) {
  return actionResult(async () => {
    requireEntityId(id);
    await apiRequest(`/api/office/categories/${id}`, { method: 'DELETE' });
    refreshOfficeCatalog();
    return null;
  });
}

/**
 * @param {{ name: string }} input
 * @returns {Promise<import('@/lib/api.server').ActionResult<TagResponse>>}
 */
export async function createTag(input) {
  return actionResult(async () => {
    requireStringField(input, 'name');
    const tag = await apiRequest('/api/office/tags', { method: 'POST', body: { name: input.name } });
    refreshOfficeCatalog();
    return tag;
  });
}

/**
 * @param {string} id
 * @param {{ name: string }} input
 * @returns {Promise<import('@/lib/api.server').ActionResult<TagResponse>>}
 */
export async function renameTag(id, input) {
  return actionResult(async () => {
    requireEntityId(id);
    requireStringField(input, 'name');
    const tag = await apiRequest(`/api/office/tags/${id}`, { method: 'PUT', body: { name: input.name } });
    refreshOfficeCatalog();
    return tag;
  });
}

/**
 * @param {string} id
 * @returns {Promise<import('@/lib/api.server').ActionResult<null>>}
 */
export async function deleteTag(id) {
  return actionResult(async () => {
    requireEntityId(id);
    await apiRequest(`/api/office/tags/${id}`, { method: 'DELETE' });
    refreshOfficeCatalog();
    return null;
  });
}
