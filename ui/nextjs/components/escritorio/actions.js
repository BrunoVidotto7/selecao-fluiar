'use server';
import { actionResult, apiRequest } from '@/lib/api.server';
import { revalidatePath } from 'next/cache';
import { isCategoryGroup } from '@/lib/category-groups';
import { invalidInput, requireIds, requireStringFields } from '@/lib/action-input.server';
import { revalidateWorkspaceData } from '@/lib/revalidate.server';

/** @typedef {{ id: string, name: string, members: { id: string, name: string, email: string }[] }} OfficeResponse */
/** @typedef {{ id: string, email: string, expiresAt: string, createdAt: string }} InvitationResponse */
/** @typedef {{ id: string, group: 'CIVIL' | 'AMBIENTACAO', name: string, productCount: number }} CategoryResponse */
/** @typedef {{ id: string, name: string, productCount: number }} TagResponse */

function requireCategoryGroup(input) {
  if (!isCategoryGroup(input.group)) throw invalidInput();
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
    requireStringFields(input, ['name']);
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
    requireStringFields(input, ['name']);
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
    requireIds(id);
    requireStringFields(input, ['name']);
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
    requireIds(id);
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
    requireStringFields(input, ['name']);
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
    requireIds(id);
    requireStringFields(input, ['name']);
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
    requireIds(id);
    await apiRequest(`/api/office/tags/${id}`, { method: 'DELETE' });
    refreshOfficeCatalog();
    return null;
  });
}
