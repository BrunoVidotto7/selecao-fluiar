import { expect, test } from 'vitest';
import { categoryOptions, groupOptions, matchesListFilters, tagOptions } from './category-filter';

const cat = (id, group, name, deleted = false, displayOrder = 500) => ({ id, group, name, deleted, displayOrder });
const tag = (id, name, deleted = false, displayOrder = 500) => ({ id, name, deleted, displayOrder });
const product = (category, tags = []) => ({ category, tags });

test('groupOptions returns only present groups in Civil -> Ambientação order including deleted categories', () => {
  const rooms = [
    { products: [product(cat('1', 'AMBIENTACAO', 'Eletrodomésticos'))] },
    { products: [product(cat('2', 'CIVIL', 'Antiga', true))] },
  ];
  expect(groupOptions(rooms)).toEqual([
    { value: 'CIVIL', label: 'Civil' },
    { value: 'AMBIENTACAO', label: 'Ambientação' },
  ]);
  expect(groupOptions([{ products: [product(cat('1', 'AMBIENTACAO', 'Sofá'))] }])).toEqual([
    { value: 'AMBIENTACAO', label: 'Ambientação' },
  ]);
  expect(groupOptions([{ products: [] }])).toEqual([]);
});

test('categoryOptions ignores deleted categories, removes duplicates and sorts by group, displayOrder and pt-BR', () => {
  const rooms = [
    { products: [
      product(cat('a2', 'AMBIENTACAO', 'Outros', false, 1000)),
      product(cat('c4', 'CIVIL', 'Zeladoria', false, 500)),
      product(cat('c2', 'CIVIL', 'Elétrica', false, 2)),
      product(cat('x', 'CIVIL', 'Antiga', true, 1)),
    ] },
    { products: [
      product(cat('a1', 'AMBIENTACAO', 'Marcenaria', false, 1)),
      product({ id: 'c3', group: 'CIVIL', name: 'Alvenaria', deleted: false }),
      product(cat('c1', 'CIVIL', 'Hidráulica', false, 1)),
      product(cat('c5', 'CIVIL', 'Outros', false, 1000)),
      product(cat('c2', 'CIVIL', 'Elétrica', false, 2)),
    ] },
  ];
  expect(categoryOptions(rooms)).toEqual([
    { value: 'c1', label: 'Hidráulica' },
    { value: 'c2', label: 'Elétrica' },
    { value: 'c3', label: 'Alvenaria' },
    { value: 'c4', label: 'Zeladoria' },
    { value: 'c5', label: 'Outros (Civil)' },
    { value: 'a1', label: 'Marcenaria' },
    { value: 'a2', label: 'Outros (Ambientação)' },
  ]);
});

test('categoryOptions disambiguates normalized name collisions across groups with Civil first', () => {
  const rooms = [
    { products: [product(cat('a', 'AMBIENTACAO', 'Outros', false, 1000)), product(cat('c', 'CIVIL', 'Outros', false, 1000))] },
    { products: [product(cat('a2', 'AMBIENTACAO', 'Acessorios')), product(cat('c2', 'CIVIL', '  Acessórios  '))] },
    { products: [product(cat('d', 'CIVIL', 'Antiga', true, 1)), product(cat('d2', 'AMBIENTACAO', 'Antiga'))] },
  ];
  expect(categoryOptions(rooms)).toEqual([
    { value: 'c2', label: '  Acessórios   (Civil)' },
    { value: 'c', label: 'Outros (Civil)' },
    { value: 'a2', label: 'Acessorios (Ambientação)' },
    { value: 'd2', label: 'Antiga' },
    { value: 'a', label: 'Outros (Ambientação)' },
  ]);
});

test('categoryOptions with a group restricts to active categories in that group without suffixes', () => {
  const rooms = [
    { products: [product(cat('a', 'AMBIENTACAO', 'Outros', false, 1000)), product(cat('c', 'CIVIL', 'Outros', false, 1000))] },
    { products: [product(cat('l', 'CIVIL', 'Luminotécnica', false, 11)), product(cat('d', 'CIVIL', 'Antiga', true, 1))] },
  ];
  expect(categoryOptions(rooms, 'CIVIL')).toEqual([
    { value: 'l', label: 'Luminotécnica' },
    { value: 'c', label: 'Outros' },
  ]);
});

test('tagOptions ignores deleted tags, deduplicates and sorts by displayOrder and pt-BR', () => {
  const rooms = [
    { products: [product(cat('1', 'CIVIL', 'Elétrica'), [tag('t6', 'Urgente'), tag('t5', 'Aluguel'), tag('tx', 'Antiga', true, 1)])] },
    { products: [product(cat('2', 'AMBIENTACAO', 'Sofá'), [tag('t3', 'Frete', false, 3), tag('t1', 'Material', false, 1), tag('t6', 'Urgente')])] },
    { products: [product(cat('3', 'CIVIL', 'Piso'), [tag('t4', 'Mão de obra', false, 4), tag('t2', 'Insumo', false, 2), { id: 't5b', name: 'Básico', deleted: false }])] },
    { products: [{ category: cat('4', 'CIVIL', 'Pintura') }] },
  ];
  expect(tagOptions(rooms)).toEqual([
    { value: 't1', label: 'Material' },
    { value: 't2', label: 'Insumo' },
    { value: 't3', label: 'Frete' },
    { value: 't4', label: 'Mão de obra' },
    { value: 't5', label: 'Aluguel' },
    { value: 't5b', label: 'Básico' },
    { value: 't6', label: 'Urgente' },
  ]);
});

test('matchesListFilters combines group, categoryId and tagId with logical AND', () => {
  const item = product(cat('1', 'CIVIL', 'Luminotécnica'), [tag('t1', 'Frete')]);
  expect(matchesListFilters(item, { group: '', categoryId: '', tagId: '' })).toBe(true);
  expect(matchesListFilters(item, { group: 'CIVIL', categoryId: '', tagId: '' })).toBe(true);
  expect(matchesListFilters(item, { group: 'AMBIENTACAO', categoryId: '', tagId: '' })).toBe(false);
  expect(matchesListFilters(item, { group: 'CIVIL', categoryId: '1', tagId: 't1' })).toBe(true);
  expect(matchesListFilters(item, { group: 'CIVIL', categoryId: '2', tagId: 't1' })).toBe(false);
  expect(matchesListFilters(item, { group: 'CIVIL', categoryId: '1', tagId: 't2' })).toBe(false);
  expect(matchesListFilters({ category: cat('1', 'CIVIL', 'Luminotécnica') }, { tagId: 't1' })).toBe(false);
});
