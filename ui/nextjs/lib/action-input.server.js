import 'server-only';
import { ApiError } from './api.server';
import { isUuid } from './route-input';

const HTTP_BAD_REQUEST = 400;
const INVALID_INPUT_DETAIL = 'Revise os dados enviados.';

export const invalidInput = () => new ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL);

export const isPlainObject = (value) => Boolean(value) && typeof value === 'object' && !Array.isArray(value);

export function requireIds(...ids) {
  if (!ids.every(isUuid)) throw invalidInput();
}

export function requireStringFields(input, fields) {
  if (!isPlainObject(input) || fields.some((field) => typeof input[field] !== 'string')) throw invalidInput();
}
