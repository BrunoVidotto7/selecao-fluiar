import { useState } from 'react';
import { CATEGORY_GROUPS, categoryGroupLabel } from './category-groups';

const GROUP_ORDER = new Map(CATEGORY_GROUPS.map(({ value }, index) => [value, index]));
const DEFAULT_DISPLAY_ORDER = 500;
const orderOf = (item) => item.displayOrder ?? DEFAULT_DISPLAY_ORDER;
const allProducts = (rooms) => rooms.flatMap((room) => room.products);
const comparePtBr = (a, b) => a.localeCompare(b, 'pt-BR', { sensitivity: 'base' });
const nameKey = (name) => name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().replace(/\s+/g, ' ').toLowerCase();
const selectedOrEmpty = (selected, options) => (options.some((option) => option.value === selected) ? selected : '');

const collidingKeys = (categories) => {
  const groupsByKey = new Map();
  for (const category of categories) {
    const key = nameKey(category.name);
    if (!groupsByKey.has(key)) groupsByKey.set(key, new Set());
    groupsByKey.get(key).add(category.group);
  }
  return new Set([...groupsByKey].filter(([, groups]) => groups.size > 1).map(([key]) => key));
};

const compareCategories = (a, b) =>
  ((GROUP_ORDER.get(a.group) ?? GROUP_ORDER.size) - (GROUP_ORDER.get(b.group) ?? GROUP_ORDER.size))
  || (orderOf(a) - orderOf(b))
  || comparePtBr(a.name, b.name);

/** Groups present in `rooms` (including deleted categories), in fixed Civil -> Ambientação order. */
export function groupOptions(rooms) {
  const present = new Set(allProducts(rooms).map((product) => product.category.group));
  return CATEGORY_GROUPS.filter(({ value }) => present.has(value)).map(({ value, label }) => ({ value, label }));
}

/** Non-deleted categories present in `rooms`, optionally scoped to `group`, disambiguating cross-group collisions. */
export function categoryOptions(rooms, group = '') {
  const byId = new Map();
  for (const product of allProducts(rooms)) {
    const { id, group: catGroup, name, deleted, displayOrder } = product.category;
    if (!deleted && (!group || catGroup === group)) byId.set(id, { id, group: catGroup, name, displayOrder });
  }
  const unique = [...byId.values()].sort(compareCategories);
  const collisions = group ? new Set() : collidingKeys(unique);
  return unique.map(({ id, group: catGroup, name }) => ({
    value: id,
    label: collisions.has(nameKey(name)) ? `${name} (${categoryGroupLabel(catGroup)})` : name,
  }));
}

/** Non-deleted tags present in the products of `rooms`, unique and sorted by displayOrder then pt-BR. */
export function tagOptions(rooms) {
  const byId = new Map();
  for (const product of allProducts(rooms)) {
    for (const tag of product.tags ?? []) {
      if (!tag.deleted) byId.set(tag.id, { value: tag.id, label: tag.name, displayOrder: tag.displayOrder });
    }
  }
  return [...byId.values()]
    .sort((a, b) => (orderOf(a) - orderOf(b)) || comparePtBr(a.label, b.label))
    .map(({ value, label }) => ({ value, label }));
}

export const matchesListFilters = (product, { group = '', categoryId = '', tagId = '' } = {}) =>
  (!group || product.category.group === group)
  && (!categoryId || product.category.id === categoryId)
  && (!tagId || (product.tags ?? []).some((tag) => tag.id === tagId));

/** List filter state; selections that leave their derived options fall back to all (''). */
export function useListFilters(rooms) {
  const [selectedGroup, setSelectedGroup] = useState('');
  const [selectedCategory, setSelectedCategory] = useState('');
  const [selectedTag, setSelectedTag] = useState('');

  const groups = groupOptions(rooms);
  const group = selectedOrEmpty(selectedGroup, groups);
  const categories = categoryOptions(rooms, group);
  const categoryId = selectedOrEmpty(selectedCategory, categories);
  const tags = tagOptions(rooms);
  const tagId = selectedOrEmpty(selectedTag, tags);

  const setGroup = (nextGroup) => {
    setSelectedGroup(nextGroup);
    setSelectedCategory('');
  };

  return {
    group, setGroup, groups,
    categoryId, setCategoryId: setSelectedCategory, categories,
    tagId, setTagId: setSelectedTag, tags,
    hasActiveFilter: Boolean(group || categoryId || tagId),
  };
}

/** status is 'all', 'pending' or 'done'; filters is the object matchesListFilters takes. */
export const matchesFilters = (product, status, filters) => (status === 'all' || (status === 'done') === product.bought)
  && matchesListFilters(product, filters);
