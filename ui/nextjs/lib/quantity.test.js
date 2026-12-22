import { describe, expect, it } from 'vitest';
import { UNIT_OPTIONS, formatQuantity, isProductUnit, parseQuantity, quantityRule, unitLabel } from './quantity';
import { QUANTITY_AREA_INVALID, QUANTITY_UNIT_INVALID, validateField, validateQuantity } from './validation';

describe('quantity', () => {
  it('lists the unit options', () => {
    expect(UNIT_OPTIONS).toEqual([
      { value: 'UNIT', label: 'Unidades' },
      { value: 'SQUARE_METER', label: 'm²' },
      { value: 'LUMP_SUM', label: 'Verba' },
    ]);
  });

  it('formats quantities in pt-BR without trailing zeros', () => {
    expect(unitLabel('LUMP_SUM')).toBe('vb.');
    expect(formatQuantity(3, 'UNIT')).toBe('3 un.');
    expect(formatQuantity(12.5, 'SQUARE_METER')).toBe('12,5 m²');
    expect(formatQuantity(8.75, 'SQUARE_METER')).toBe('8,75 m²');
    expect(formatQuantity(2.0, 'SQUARE_METER')).toBe('2 m²');
    expect(formatQuantity(1, 'LUMP_SUM')).toBe('1 vb.');
    expect(formatQuantity(2, 'LUMP_SUM')).toBe('2 vb.');
  });

  it('identifies supported product units', () => {
    expect(isProductUnit('UNIT')).toBe(true);
    expect(isProductUnit('SQUARE_METER')).toBe(true);
    expect(isProductUnit('LUMP_SUM')).toBe(true);
    expect(isProductUnit('OTHER')).toBe(false);
    expect(isProductUnit('')).toBe(false);
    expect(isProductUnit(null)).toBe(false);
  });

  it('parses only comma decimals', () => {
    expect(parseQuantity('12,5')).toBe(12.5);
    expect(parseQuantity('3')).toBe(3);
    expect(Number.isNaN(parseQuantity('12.5'))).toBe(true);
    expect(Number.isNaN(parseQuantity('abc'))).toBe(true);
    expect(Number.isNaN(parseQuantity(''))).toBe(true);
  });

  it('validates by unit', () => {
    expect(validateQuantity('1,5', 'UNIT')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('0', 'UNIT')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('1000', 'UNIT')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('999', 'UNIT')).toBe('');
    expect(validateQuantity('0', 'SQUARE_METER')).toBe(QUANTITY_AREA_INVALID);
    expect(validateQuantity('0,005', 'SQUARE_METER')).toBe(QUANTITY_AREA_INVALID);
    expect(validateQuantity('1000', 'SQUARE_METER')).toBe(QUANTITY_AREA_INVALID);
    expect(validateQuantity('12.5', 'SQUARE_METER')).toBe(QUANTITY_AREA_INVALID);
    expect(validateQuantity('12,5', 'SQUARE_METER')).toBe('');
    expect(validateQuantity('999,99', 'SQUARE_METER')).toBe('');
    expect(validateQuantity('1,5', 'LUMP_SUM')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('0', 'LUMP_SUM')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('1000', 'LUMP_SUM')).toBe(QUANTITY_UNIT_INVALID);
    expect(validateQuantity('1', 'LUMP_SUM')).toBe('');
    expect(validateQuantity('999', 'LUMP_SUM')).toBe('');
  });

  it('exposes a validateField rule', () => {
    expect(validateField('quantity', { quantity: '2,5' }, quantityRule('UNIT'))).toBe(QUANTITY_UNIT_INVALID);
    expect(validateField('quantity', { quantity: '2,5' }, quantityRule('SQUARE_METER'))).toBe('');
    expect(validateField('quantity', { quantity: '2,5' }, quantityRule('LUMP_SUM'))).toBe(QUANTITY_UNIT_INVALID);
    expect(validateField('quantity', { quantity: '' }, quantityRule('UNIT'))).toBe('Preencha este campo.');
  });
});
