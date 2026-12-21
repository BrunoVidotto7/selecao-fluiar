export const CATEGORY_GROUPS = Object.freeze([
  Object.freeze({ value: 'CIVIL', label: 'Civil' }),
  Object.freeze({ value: 'AMBIENTACAO', label: 'Ambientação' }),
]);

const GROUP_LABELS = new Map(CATEGORY_GROUPS.map(({ value, label }) => [value, label]));

export const isCategoryGroup = (value) => typeof value === 'string' && GROUP_LABELS.has(value);

export const categoryGroupLabel = (group) => GROUP_LABELS.get(group) ?? '';

export const formatCategoryLabel = (category) => `${categoryGroupLabel(category.group)} · ${category.name}`;
