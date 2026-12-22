import { afterEach, expect, test, vi } from 'vitest';
import { act, fireEvent, render, screen } from '@testing-library/react';
import RoomTable from './RoomTable';
import { FeedbackProvider } from '../feedback/Feedback';
import { QUANTITY_UNIT_INVALID } from '@/lib/validation';
import { LIST, PRODUCT, ROOM, SECOND_PRODUCT } from '@/test-support/fixtures';

vi.mock('next/navigation', () => ({ unstable_rethrow: vi.fn(), usePathname: () => '/listas' }));
afterEach(() => vi.useRealTimers());

const renderRoom = (overrides = {}) => {
  const props = { room: ROOM, products: [PRODUCT], showAdd: true, listBase: `/listas/${LIST.id}`,
    pendingIds: new Set(), onToggle: vi.fn().mockResolvedValue({ ok: true, data: PRODUCT }),
    onQty: vi.fn().mockResolvedValue({ ok: true, data: PRODUCT }),
    onRemove: vi.fn().mockResolvedValue({ ok: true, data: undefined }), onDeleteNote: vi.fn(), ...overrides };
  return { ...render(<FeedbackProvider><RoomTable {...props} /></FeedbackProvider>), props };
};

test('the room-add link uses the actual room UUID and null price remains Sem preço', () => {
  renderRoom({ products: [{ ...PRODUCT, unitPrice: null }] });
  expect(screen.getByRole('link', { name: 'novo item em Cozinha' }).getAttribute('href'))
    .toBe(`/listas/${LIST.id}/produtos/novo?ambiente=${ROOM.id}`);
  expect(screen.getByText('Sem preço')).toBeTruthy();
});

test('pendingIds disable every mutation control of that row only', () => {
  renderRoom({ products: [PRODUCT, SECOND_PRODUCT], pendingIds: new Set([PRODUCT.id]) });
  expect(screen.getByRole('checkbox', { name: 'Comprado: Batedeira' }).disabled).toBe(true);
  expect(screen.getAllByRole('textbox', { name: 'Quantidade' })[0].disabled).toBe(true);
  expect(screen.getByRole('button', { name: 'Remover Batedeira' }).disabled).toBe(true);
  expect(screen.getByRole('checkbox', { name: 'Comprado: Sofá' }).disabled).toBe(false);
});

test('a purchase tap validates an unfinished quantity even before blur', async () => {
  const { props } = renderRoom();
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  fireEvent.change(qty, { target: { value: '' } });
  fireEvent.click(screen.getByRole('checkbox', { name: 'Comprado: Batedeira' }));
  await act(async () => {});
  expect(props.onToggle).not.toHaveBeenCalled();
  expect(props.onQty).not.toHaveBeenCalled();
  expect(qty.value).toBe('');
  expect(qty.getAttribute('aria-invalid')).toBe('true');
});

test('a purchase tap persists a valid unblurred quantity draft without buying yet', async () => {
  let resolve;
  const onQty = vi.fn(() => new Promise((done) => { resolve = done; }));
  const { props } = renderRoom({ onQty });
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  const checkbox = screen.getByRole('checkbox', { name: 'Comprado: Batedeira' });
  fireEvent.change(qty, { target: { value: '3' } });
  fireEvent.click(checkbox);
  fireEvent.click(checkbox);
  expect(onQty).toHaveBeenCalledExactlyOnceWith(PRODUCT.id, 3);
  expect(props.onToggle).not.toHaveBeenCalled();
  expect(checkbox.checked).toBe(false);
  await act(async () => resolve({ ok: true, data: { ...PRODUCT, quantity: 3 } }));
  expect(qty.value).toBe('2');
  expect(checkbox.checked).toBe(false);
});

test('the confirmation expires at 2500ms so the next tap only arms instead of deleting', () => {
  vi.useFakeTimers();
  const { props } = renderRoom();
  fireEvent.click(screen.getByRole('button', { name: 'Remover Batedeira' }));
  act(() => vi.advanceTimersByTime(2499));
  expect(screen.getByRole('button', { name: 'Confirmar remoção de Batedeira' })).toBeTruthy();
  act(() => vi.advanceTimersByTime(1));
  fireEvent.click(screen.getByRole('button', { name: 'Remover Batedeira' }));
  expect(screen.getByRole('link', { name: 'Batedeira' })).toBeTruthy();
  expect(props.onRemove).not.toHaveBeenCalled();
});

test('Enter followed by blur saves once and a failed ActionResult restores saved quantity', async () => {
  let resolve;
  const onQty = vi.fn(() => new Promise((done) => { resolve = done; }));
  const { props } = renderRoom({ onQty });
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  fireEvent.change(qty, { target: { value: '3' } });
  qty.focus();
  fireEvent.keyDown(qty, { key: 'Enter' });
  fireEvent.blur(qty);
  fireEvent.click(screen.getByRole('checkbox', { name: 'Comprado: Batedeira' }));
  fireEvent.click(screen.getByRole('button', { name: 'Remover Batedeira' }));
  fireEvent.click(screen.getByRole('button', { name: /remoção|Remover/ }));
  expect(onQty).toHaveBeenCalledExactlyOnceWith(PRODUCT.id, 3);
  expect(props.onToggle).not.toHaveBeenCalled();
  expect(props.onRemove).not.toHaveBeenCalled();
  await act(async () => resolve({ ok: false, status: 503, detail: 'Tente novamente.', errors: {} }));
  expect(qty.value).toBe('2');
  fireEvent.blur(qty);
  expect(onQty).toHaveBeenCalledOnce();
});

test('a confirmed server quantity replaces an unfinished draft without resetting on unchanged server props', () => {
  const view = renderRoom();
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  fireEvent.change(qty, { target: { value: '' } });
  fireEvent.blur(qty);
  view.rerender(<FeedbackProvider><RoomTable {...view.props} products={[{ ...PRODUCT, bought: true }]} /></FeedbackProvider>);
  expect(qty.value).toBe('');
  expect(qty.getAttribute('aria-invalid')).toBe('true');
  view.rerender(<FeedbackProvider><RoomTable {...view.props} products={[{ ...PRODUCT, quantity: 5 }]} /></FeedbackProvider>);
  expect(qty.value).toBe('5');
  expect(qty.getAttribute('aria-invalid')).toBe('false');
  expect(view.props.onQty).not.toHaveBeenCalled();
});

test('unmount clears the removal confirmation timer', () => {
  vi.useFakeTimers();
  const view = renderRoom();
  const existingTimers = vi.getTimerCount();
  fireEvent.click(screen.getByRole('button', { name: 'Remover Batedeira' }));
  expect(vi.getTimerCount()).toBe(existingTimers + 1);
  view.unmount();
  expect(vi.getTimerCount()).toBe(0);
});

test('admin item shows store source and partial sync status', () => {
  renderRoom({ products: [{ ...PRODUCT, storeSync: { sourceUrl: 'https://moveca.com.br/products/chair', store: 'moveca', enabled: true, status: 'partial', lastSyncedAt: '2026-11-04T12:00:00Z' } }] });
  expect(screen.getByRole('link', { name: 'Origem: Moveca' }).getAttribute('href')).toBe('https://moveca.com.br/products/chair');
  expect(screen.getByText(/Atualização parcial/)).toBeTruthy();
  expect(screen.getByText(/Última atualização completa:/)).toBeTruthy();
});

const AREA = { ...PRODUCT, unit: 'SQUARE_METER', quantity: 12.5, unitPrice: 100 };

test('a square meter item shows the pt-BR quantity, the unit label and the area price text', () => {
  renderRoom({ products: [AREA] });
  expect(screen.getByRole('textbox', { name: 'Quantidade' }).value).toBe('12,5');
  expect(screen.getByText('m²')).toBeTruthy();
  expect(screen.getByText(/12,5 m² × R\$\s100,00/)).toBeTruthy();
});

test('editing a square meter quantity with a comma saves the decimal number', async () => {
  const { props } = renderRoom({ products: [AREA] });
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  fireEvent.change(qty, { target: { value: '13,5' } });
  fireEvent.blur(qty);
  await act(async () => {});
  expect(props.onQty).toHaveBeenCalledExactlyOnceWith(PRODUCT.id, 13.5);
});

test('a decimal quantity on a unit item shows the unit message and does not save', async () => {
  const { props } = renderRoom();
  expect(screen.getByText('un.')).toBeTruthy();
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  fireEvent.change(qty, { target: { value: '1,5' } });
  fireEvent.blur(qty);
  await act(async () => {});
  expect(screen.getByText(QUANTITY_UNIT_INVALID)).toBeTruthy();
  expect(props.onQty).not.toHaveBeenCalled();
});

test('a lump sum item displays vb. and validates integer quantities inline', async () => {
  const lumpSum = { ...PRODUCT, unit: 'LUMP_SUM', quantity: 2, unitPrice: 500 };
  const { props } = renderRoom({ products: [lumpSum] });
  const qty = screen.getByRole('textbox', { name: 'Quantidade' });
  expect(qty.value).toBe('2');
  expect(screen.getByText('vb.')).toBeTruthy();
  expect(screen.getByText(/2 vb\. × R\$\s500,00/)).toBeTruthy();
  fireEvent.change(qty, { target: { value: '1,5' } });
  fireEvent.blur(qty);
  await act(async () => {});
  expect(screen.getByText(QUANTITY_UNIT_INVALID)).toBeTruthy();
  expect(props.onQty).not.toHaveBeenCalled();
  fireEvent.change(qty, { target: { value: '3' } });
  fireEvent.blur(qty);
  await act(async () => {});
  expect(props.onQty).toHaveBeenCalledExactlyOnceWith(PRODUCT.id, 3);
});

test('print checkboxes report item and room selection without touching purchase', () => {
  const onSelect = vi.fn();
  const onSelectRoom = vi.fn();
  const { props } = renderRoom({ products: [PRODUCT, SECOND_PRODUCT], selected: new Set([SECOND_PRODUCT.id]),
    onSelect, onSelectRoom, roomSelected: false });
  expect(screen.getByRole('checkbox', { name: 'Imprimir: Batedeira' }).checked).toBe(false);
  expect(screen.getByRole('checkbox', { name: 'Imprimir: Sofá' }).checked).toBe(true);
  fireEvent.click(screen.getByRole('checkbox', { name: 'Imprimir: Batedeira' }));
  expect(onSelect).toHaveBeenCalledExactlyOnceWith(PRODUCT.id);
  fireEvent.click(screen.getByRole('checkbox', { name: 'Selecionar todos de Cozinha' }));
  expect(onSelectRoom).toHaveBeenCalledOnce();
  expect(props.onToggle).not.toHaveBeenCalled();
});

test('the room print checkbox reflects roomSelected and the new-item row spans the extra column', () => {
  const { container } = renderRoom({ selected: new Set(), onSelect: vi.fn(), onSelectRoom: vi.fn(), roomSelected: true });
  expect(screen.getByRole('checkbox', { name: 'Selecionar todos de Cozinha' }).checked).toBe(true);
  expect(container.querySelector('tr.new td[colspan]').getAttribute('colspan')).toBe('4');
  expect(container.querySelectorAll('thead th')).toHaveLength(5);
  expect(container.querySelectorAll('tr.new td')).toHaveLength(2);
});

test('profile notes show the author, can be deleted after confirmation and have no edit field', () => {
  const notes = [{ clientId: 'c1', clientName: 'Mariana', text: 'Prefiro cinza', updatedAt: '2026-11-05T12:00:00Z' }];
  const { props } = renderRoom({ products: [{ ...PRODUCT, clientNotes: notes }] });
  expect(screen.getByText('Mariana: Prefiro cinza')).toBeTruthy();
  expect(screen.queryByRole('textbox', { name: /Observação:/ })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: 'Excluir observação de Mariana' }));
  fireEvent.click(screen.getByRole('button', { name: 'Excluir' }));
  expect(props.onDeleteNote).toHaveBeenCalledWith(PRODUCT.id, 'c1');
});

test('a note delete is disabled while the row is busy and works once it is free', () => {
  const notes = [{ clientId: 'c1', clientName: 'Mariana', text: 'Prefiro cinza', updatedAt: '2026-11-05T12:00:00Z' }];
  const products = [{ ...PRODUCT, clientNotes: notes }];
  const { props, rerender } = renderRoom({ products, pendingIds: new Set([PRODUCT.id]) });
  const view = (pendingIds) => rerender(<FeedbackProvider><RoomTable {...props} pendingIds={pendingIds} /></FeedbackProvider>);
  expect(screen.getByRole('button', { name: 'Excluir observação de Mariana' }).disabled).toBe(true);
  view(new Set());
  fireEvent.click(screen.getByRole('button', { name: 'Excluir observação de Mariana' }));
  fireEvent.click(screen.getByRole('button', { name: 'Excluir' }));
  expect(props.onDeleteNote).toHaveBeenCalledWith(PRODUCT.id, 'c1');
});

test('a failing note delete does not become an unhandled rejection', async () => {
  const notes = [{ clientId: 'c1', clientName: 'Mariana', text: 'Prefiro cinza', updatedAt: '2026-11-05T12:00:00Z' }];
  const onDeleteNote = vi.fn().mockRejectedValue(new Error('boom'));
  renderRoom({ products: [{ ...PRODUCT, clientNotes: notes }], onDeleteNote });
  fireEvent.click(screen.getByRole('button', { name: 'Excluir observação de Mariana' }));
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Excluir' })); });
  expect(onDeleteNote).toHaveBeenCalledTimes(1);
});

test('renders group and category label and tag badges including deleted tags', () => {
  const tags = [
    { id: 't1', name: 'Frete', deleted: false },
    { id: 't2', name: 'Antiga', deleted: true },
  ];
  renderRoom({ products: [{ ...PRODUCT, tags }] });
  expect(screen.getByText('Ambientação · Eletrodomésticos', { selector: '.ro-cat' })).toBeTruthy();
  const list = screen.getByRole('list', { name: 'Tags' });
  expect([...list.querySelectorAll('.ro-tag')].map((el) => el.textContent)).toEqual(['Frete', 'Antiga']);
});

test('omits tag list when the item has no tags', () => {
  renderRoom({ products: [{ ...PRODUCT, tags: [] }] });
  expect(screen.queryByRole('list', { name: 'Tags' })).toBeNull();
});
