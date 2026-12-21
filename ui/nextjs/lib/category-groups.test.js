import { expect, test } from 'vitest';
import { CATEGORY_GROUPS, categoryGroupLabel, formatCategoryLabel, isCategoryGroup } from './category-groups';

test('lists fixed category groups in Civil then Ambientação order', () => {
  expect(CATEGORY_GROUPS).toEqual([
    { value: 'CIVIL', label: 'Civil' },
    { value: 'AMBIENTACAO', label: 'Ambientação' },
  ]);
});

test('validates known category group values', () => {
  expect(isCategoryGroup('CIVIL')).toBe(true);
  expect(isCategoryGroup('AMBIENTACAO')).toBe(true);
  expect(isCategoryGroup('civil')).toBe(false);
  expect(isCategoryGroup('OUTRO')).toBe(false);
  expect(isCategoryGroup('')).toBe(false);
  expect(isCategoryGroup(null)).toBe(false);
  expect(isCategoryGroup(undefined)).toBe(false);
});

test('returns labels for category groups', () => {
  expect(categoryGroupLabel('CIVIL')).toBe('Civil');
  expect(categoryGroupLabel('AMBIENTACAO')).toBe('Ambientação');
  expect(categoryGroupLabel('OUTRO')).toBe('');
});

test('formats a category with its group prefix', () => {
  expect(formatCategoryLabel({ group: 'CIVIL', name: 'Luminotécnica' })).toBe('Civil · Luminotécnica');
  expect(formatCategoryLabel({ group: 'AMBIENTACAO', name: 'Eletrodomésticos' })).toBe('Ambientação · Eletrodomésticos');
});
