import { beforeEach, expect, test, vi } from 'vitest';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import TagManager from './TagManager';
import { createTag, deleteTag, renameTag } from './actions';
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

const FRETE = '11111111-1111-4111-8111-111111111111';
const URGENTE = '22222222-2222-4222-8222-222222222222';
const TAGS = [
  { id: FRETE, name: 'Frete', productCount: 5 },
  { id: '33333333-3333-4333-8333-333333333333', name: 'Material', productCount: 1 },
  { id: URGENTE, name: 'Urgente', productCount: 0 },
];

beforeEach(() => {
  vi.clearAllMocks();
  createTag.mockReset().mockResolvedValue({ ok: true, data: {} });
  renameTag.mockReset().mockResolvedValue({ ok: true, data: {} });
  deleteTag.mockReset().mockResolvedValue({ ok: true, data: null });
});

const view = () => render(<FeedbackProvider><TagManager tags={TAGS} /></FeedbackProvider>);
const click = async (name) => { await act(async () => { fireEvent.click(screen.getByRole('button', { name })); }); };

test('renders tags in the given order with product counts', () => {
  view();
  expect(screen.getByRole('heading', { name: 'Tags' })).toBeTruthy();
  const rows = screen.getAllByRole('listitem');
  expect(rows.map((row) => within(row).getByText(/^(Frete|Material|Urgente)$/).textContent)).toEqual(['Frete', 'Material', 'Urgente']);
  expect(within(rows[0]).getByText('5 produtos')).toBeTruthy();
  expect(within(rows[1]).getByText('1 produto')).toBeTruthy();
  expect(within(rows[2]).queryByText(/produto/)).toBeNull();
});

test('adds a tag', async () => {
  view();
  fireEvent.change(screen.getByLabelText('Nova tag'), { target: { value: 'Montagem' } });
  await click('Adicionar');
  expect(createTag).toHaveBeenCalledWith({ name: 'Montagem' });
  expect(screen.getByText('Tag adicionada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('shows field error from API', async () => {
  createTag.mockResolvedValue({ ok: false, status: 409, detail: 'Conflito.', errors: { name: 'Já existe uma tag com esse nome.' } });
  view();
  fireEvent.change(screen.getByLabelText('Nova tag'), { target: { value: 'Frete' } });
  await click('Adicionar');
  expect(screen.getByText('Já existe uma tag com esse nome.')).toBeTruthy();
});

test('validates locally', async () => {
  view();
  await click('Adicionar');
  expect(screen.getByText('Informe o nome da tag.')).toBeTruthy();
  expect(createTag).not.toHaveBeenCalled();
});

test('rejects names over 60 characters locally', async () => {
  view();
  fireEvent.change(screen.getByLabelText('Nova tag'), { target: { value: 'a'.repeat(61) } });
  await click('Adicionar');
  expect(screen.getByText('Use até 60 caracteres.')).toBeTruthy();
  expect(createTag).not.toHaveBeenCalled();
});

test('renames inline', async () => {
  view();
  await click('Renomear Frete');
  const input = screen.getByLabelText('Nome da tag');
  expect(input.value).toBe('Frete');
  fireEvent.change(input, { target: { value: 'Entrega' } });
  await click('Salvar');
  expect(renameTag).toHaveBeenCalledWith(FRETE, { name: 'Entrega' });
  expect(screen.getByText('Tag renomeada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('cancel restores the row', async () => {
  view();
  await click('Renomear Frete');
  fireEvent.change(screen.getByLabelText('Nome da tag'), { target: { value: 'Outra' } });
  await click('Cancelar');
  expect(screen.queryByLabelText('Nome da tag')).toBeNull();
  expect(screen.getByText('Frete')).toBeTruthy();
  expect(renameTag).not.toHaveBeenCalled();
});

test('confirms delete with product count', async () => {
  view();
  await click('Apagar Frete');
  expect(screen.getByText('Apagar a tag Frete? 5 produtos continuam com ela, mas ela some dos filtros.')).toBeTruthy();
  await click('Apagar tag');
  expect(deleteTag).toHaveBeenCalledWith(FRETE);
  expect(screen.getByText('Tag apagada.')).toBeTruthy();
  expect(refresh).toHaveBeenCalled();
});

test('delete confirmation is short when the tag has no products', async () => {
  view();
  await click('Apagar Urgente');
  expect(screen.getByText('Apagar a tag Urgente?', { selector: 'p' })).toBeTruthy();
});

test('with a rename open, the new tag label still points at the add input and ids are unique', async () => {
  const { container } = view();
  await click('Renomear Frete');
  const add = screen.getByLabelText('Nova tag');
  const rename = screen.getByLabelText('Nome da tag');
  expect(add).not.toBe(rename);
  const ids = Array.from(container.querySelectorAll('[id]'), (el) => el.id);
  expect(new Set(ids).size).toBe(ids.length);
});

test('an API field error in a rename row is tied to that row input', async () => {
  renameTag.mockResolvedValue({ ok: false, status: 409, detail: 'Conflito.', errors: { name: 'Já existe uma tag com esse nome.' } });
  view();
  await click('Renomear Frete');
  fireEvent.change(screen.getByLabelText('Nome da tag'), { target: { value: 'Material' } });
  await click('Salvar');
  const input = screen.getByLabelText('Nome da tag');
  expect(document.getElementById(input.getAttribute('aria-describedby')).textContent).toBe('Já existe uma tag com esse nome.');
  expect(screen.getByLabelText('Nova tag').getAttribute('aria-invalid')).toBe('false');
});

test('delete confirmation uses the singular verb for one product', async () => {
  view();
  await click('Apagar Material');
  expect(screen.getByText('Apagar a tag Material? 1 produto continua com ela, mas ela some dos filtros.')).toBeTruthy();
});
