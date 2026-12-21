import { beforeEach, expect, test, vi } from 'vitest';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import CategoryManager from './CategoryManager';
import { createCategory, deleteCategory, renameCategory } from './actions';
import { FeedbackProvider } from '../feedback/Feedback';

const { refresh } = vi.hoisted(() => ({ refresh: vi.fn() }));
vi.mock('next/navigation', () => ({
  useRouter: () => ({ refresh, push: vi.fn() }),
  usePathname: () => '/escritorio',
  unstable_rethrow: vi.fn(),
}));
vi.mock('./actions', () => ({
  createCategory: vi.fn(), renameCategory: vi.fn(), deleteCategory: vi.fn(),
  createTag: vi.fn(), renameTag: vi.fn(), deleteTag: vi.fn(),
  inviteMember: vi.fn(), renameOffice: vi.fn(), revokeInvitation: vi.fn(),
}));

const PEDRAS = '11111111-1111-4111-8111-111111111111';
const PAISAGISMO = '22222222-2222-4222-8222-222222222222';
const CATEGORIES = [
  { id: PEDRAS, group: 'CIVIL', name: 'Pedras', productCount: 12 },
  { id: '33333333-3333-4333-8333-333333333333', group: 'AMBIENTACAO', name: 'Tecidos', productCount: 1 },
  { id: PAISAGISMO, group: 'AMBIENTACAO', name: 'Paisagismo', productCount: 0 },
];

beforeEach(() => {
  vi.clearAllMocks();
  createCategory.mockReset().mockResolvedValue({ ok: true, data: {} });
  renameCategory.mockReset().mockResolvedValue({ ok: true, data: {} });
  deleteCategory.mockReset().mockResolvedValue({ ok: true, data: null });
});

const view = () => render(<FeedbackProvider><CategoryManager categories={CATEGORIES} /></FeedbackProvider>);
const click = async (name, scope = screen) => {
  await act(async () => { fireEvent.click(scope.getByRole('button', { name })); });
};
const groupSection = (name) => screen.getByRole('region', { name });

test('renders Civil and Ambientação headings in order without edit or delete buttons on groups', () => {
  view();
  expect(screen.getByRole('heading', { name: 'Categorias' })).toBeTruthy();
  const groupHeadings = screen.getAllByRole('heading', { level: 3 });
  expect(groupHeadings.map((h) => h.textContent)).toEqual(['Civil', 'Ambientação']);
  expect(screen.queryByRole('button', { name: /Renomear Civil|Apagar Civil|Renomear Ambientação|Apagar Ambientação/ })).toBeNull();

  const civilRows = within(groupSection('Civil')).getAllByRole('listitem');
  expect(civilRows.map((row) => within(row).getByText('Pedras').textContent)).toEqual(['Pedras']);
  expect(within(civilRows[0]).getByText('12 produtos')).toBeTruthy();

  const ambientacaoRows = within(groupSection('Ambientação')).getAllByRole('listitem');
  expect(ambientacaoRows.map((row) => within(row).getByText(/^(Tecidos|Paisagismo)$/).textContent)).toEqual(['Tecidos', 'Paisagismo']);
  expect(within(ambientacaoRows[0]).getByText('1 produto')).toBeTruthy();
  expect(within(ambientacaoRows[1]).queryByText(/produto/)).toBeNull();
});

test('adds a category under Civil', async () => {
  view();
  const civil = within(groupSection('Civil'));
  fireEvent.change(civil.getByLabelText('Nova categoria em Civil'), { target: { value: 'Revestimentos' } });
  await click('Adicionar', civil);
  expect(createCategory).toHaveBeenCalledWith({ group: 'CIVIL', name: 'Revestimentos' });
  expect(screen.getByText('Categoria adicionada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('adds a category under Ambientação', async () => {
  view();
  const ambientacao = within(groupSection('Ambientação'));
  fireEvent.change(ambientacao.getByLabelText('Nova categoria em Ambientação'), { target: { value: 'Cortinas' } });
  await click('Adicionar', ambientacao);
  expect(createCategory).toHaveBeenCalledWith({ group: 'AMBIENTACAO', name: 'Cortinas' });
  expect(screen.getByText('Categoria adicionada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('shows field error from API', async () => {
  createCategory.mockResolvedValue({ ok: false, status: 409, detail: 'Conflito.', errors: { name: 'Já existe uma categoria com esse nome neste grupo.' } });
  view();
  const civil = within(groupSection('Civil'));
  fireEvent.change(civil.getByLabelText('Nova categoria em Civil'), { target: { value: 'Pedras' } });
  await click('Adicionar', civil);
  expect(civil.getByText('Já existe uma categoria com esse nome neste grupo.')).toBeTruthy();
  expect(within(groupSection('Ambientação')).getByLabelText('Nova categoria em Ambientação').getAttribute('aria-invalid')).toBe('false');
});

test('validates locally', async () => {
  view();
  const civil = within(groupSection('Civil'));
  await click('Adicionar', civil);
  expect(civil.getByText('Informe o nome da categoria.')).toBeTruthy();
  expect(createCategory).not.toHaveBeenCalled();
});

test('rejects names over 60 characters locally', async () => {
  view();
  const civil = within(groupSection('Civil'));
  fireEvent.change(civil.getByLabelText('Nova categoria em Civil'), { target: { value: 'a'.repeat(61) } });
  await click('Adicionar', civil);
  expect(civil.getByText('Use até 60 caracteres.')).toBeTruthy();
  expect(createCategory).not.toHaveBeenCalled();
});

test('renames inline without changing group', async () => {
  view();
  await click('Renomear Pedras');
  const input = screen.getByLabelText('Nome da categoria');
  expect(input.value).toBe('Pedras');
  fireEvent.change(input, { target: { value: 'Pedras naturais' } });
  await click('Salvar');
  expect(renameCategory).toHaveBeenCalledWith(PEDRAS, { name: 'Pedras naturais' });
  expect(screen.getByText('Categoria renomeada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('cancel restores the row', async () => {
  view();
  await click('Renomear Pedras');
  fireEvent.change(screen.getByLabelText('Nome da categoria'), { target: { value: 'Outra' } });
  await click('Cancelar');
  expect(screen.queryByLabelText('Nome da categoria')).toBeNull();
  expect(screen.getByText('Pedras')).toBeTruthy();
  expect(renameCategory).not.toHaveBeenCalled();
});

test('confirms delete with product count', async () => {
  view();
  await click('Apagar Pedras');
  expect(screen.getByText('Apagar a categoria Pedras? 12 produtos continuam com ela, mas ela some dos filtros.')).toBeTruthy();
  await click('Apagar categoria');
  expect(deleteCategory).toHaveBeenCalledWith(PEDRAS);
  expect(screen.getByText('Categoria apagada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('delete confirmation is short when the category has no products', async () => {
  view();
  await click('Apagar Paisagismo');
  expect(screen.getByText('Apagar a categoria Paisagismo?', { selector: 'p' })).toBeTruthy();
});

test('with a rename open, both add inputs keep distinct labels and all ids are unique', async () => {
  const { container } = view();
  await click('Renomear Pedras');
  const addCivil = screen.getByLabelText('Nova categoria em Civil');
  const addAmbientacao = screen.getByLabelText('Nova categoria em Ambientação');
  const rename = screen.getByLabelText('Nome da categoria');
  expect(addCivil).not.toBe(rename);
  expect(addAmbientacao).not.toBe(rename);
  expect(addCivil).not.toBe(addAmbientacao);
  const ids = Array.from(container.querySelectorAll('[id]'), (el) => el.id);
  expect(new Set(ids).size).toBe(ids.length);
});

test('an API field error in a rename row is tied to that row input', async () => {
  renameCategory.mockResolvedValue({ ok: false, status: 409, detail: 'Conflito.', errors: { name: 'Já existe uma categoria com esse nome neste grupo.' } });
  view();
  await click('Renomear Pedras');
  fireEvent.change(screen.getByLabelText('Nome da categoria'), { target: { value: 'Tecidos' } });
  await click('Salvar');
  const input = screen.getByLabelText('Nome da categoria');
  expect(document.getElementById(input.getAttribute('aria-describedby')).textContent).toBe('Já existe uma categoria com esse nome neste grupo.');
  expect(screen.getByLabelText('Nova categoria em Civil').getAttribute('aria-invalid')).toBe('false');
  expect(screen.getByLabelText('Nova categoria em Ambientação').getAttribute('aria-invalid')).toBe('false');
});

test('delete confirmation uses the singular verb for one product', async () => {
  view();
  await click('Apagar Tecidos');
  expect(screen.getByText('Apagar a categoria Tecidos? 1 produto continua com ela, mas ela some dos filtros.')).toBeTruthy();
});
