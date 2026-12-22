export const UNIT_OPTIONS = [
  { value: 'UNIT', label: 'Unidades' },
  { value: 'SQUARE_METER', label: 'm²' },
  { value: 'LUMP_SUM', label: 'Verba' },
];

const UNIT_LABELS = { UNIT: 'un.', SQUARE_METER: 'm²', LUMP_SUM: 'vb.' };
const NUMBER_FORMAT = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 });

export const formatNumber = (quantity) => NUMBER_FORMAT.format(quantity);
export const unitLabel = (unit) => UNIT_LABELS[unit] ?? UNIT_LABELS.UNIT;
export const isProductUnit = (unit) => Object.hasOwn(UNIT_LABELS, unit);
export const formatQuantity = (quantity, unit) => `${formatNumber(quantity)} ${unitLabel(unit)}`;

// Only digits with an optional comma decimal ("12,5"); anything else is NaN.
export function parseQuantity(text) {
  const value = String(text ?? '').trim();
  return /^\d+(,\d+)?$/.test(value) ? Number(value.replace(',', '.')) : NaN;
}

export const quantityRule = (unit) => ({ required: true, quantity: unit });
