import { expect, test } from 'vitest';
import { categoryOptions, groupOptions, matchesListFilters, tagOptions } from './category-filter';

const cat = (id, group, name, deleted = false) => ({ id, group, name, deleted });
const tag = (id, name, deleted = false) => ({ id, name, deleted });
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

test('categoryOptions ignores deleted categories, removes duplicates and sorts in pt-BR', () => {
  const rooms = [
    { products: [product(cat('4', 'AMBIENTACAO', 'Outros')), product(cat('2', 'CIVIL', 'Elétrica')), product(cat('x', 'CIVIL', 'Antiga', true))] },
    { products: [product(cat('3', 'CIVIL', 'luminotécnica')), product(cat('1', 'CIVIL', 'Acústica')), product(cat('2', 'CIVIL', 'Elétrica'))] },
  ];
  expect(categoryOptions(rooms).map((o) => o.label)).toEqual(['Acústica', 'Elétrica', 'luminotécnica', 'Outros']);
  expect(categoryOptions(rooms)[0]).toEqual({ value: '1', label: 'Acústica' });
});

test('categoryOptions disambiguates normalized name collisions across groups with Civil first', () => {
  const rooms = [
    { products: [product(cat('a', 'AMBIENTACAO', 'Outros')), product(cat('c', 'CIVIL', 'Outros'))] },
    { products: [product(cat('a2', 'AMBIENTACAO', 'Acessorios')), product(cat('c2', 'CIVIL', '  Acessórios  '))] },
    { products: [product(cat('d', 'CIVIL', 'Antiga', true)), product(cat('d2', 'AMBIENTACAO', 'Antiga'))] },
  ];
  expect(categoryOptions(rooms)).toEqual([
    { value: 'c2', label: '  Acessórios   (Civil)' },
    { value: 'a2', label: 'Acessorios (Ambientação)' },
    { value: 'd2', label: 'Antiga' },
    { value: 'c', label: 'Outros (Civil)' },
    { value: 'a', label: 'Outros (Ambientação)' },
  ]);
});

test('categoryOptions with a group restricts to active categories in that group without suffixes', () => {
  const rooms = [
    { products: [product(cat('a', 'AMBIENTACAO', 'Outros')), product(cat('c', 'CIVIL', 'Outros'))] },
    { products: [product(cat('l', 'CIVIL', 'Luminotécnica')), product(cat('d', 'CIVIL', 'Antiga', true))] },
  ];
  expect(categoryOptions(rooms, 'CIVIL')).toEqual([
    { value: 'l', label: 'Luminotécnica' },
    { value: 'c', label: 'Outros' },
  ]);
});

test('tagOptions ignores deleted tags, deduplicates and sorts in pt-BR', () => {
  const rooms = [
    { products: [product(cat('1', 'CIVIL', 'Elétrica'), [tag('t2', 'Urgente'), tag('t3', 'Antiga', true)])] },
    { products: [product(cat('2', 'AMBIENTACAO', 'Sofá'), [tag('t1', 'frete'), tag('t2', 'Urgente')])] },
    { products: [{ category: cat('3', 'CIVIL', 'Piso') }] },
  ];
  expect(tagOptions(rooms)).toEqual([
    { value: 't1', label: 'frete' },
    { value: 't2', label: 'Urgente' },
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
