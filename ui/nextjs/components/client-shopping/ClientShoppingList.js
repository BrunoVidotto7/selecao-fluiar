'use client';
import { useRef, useState } from 'react';
import { unstable_rethrow, useRouter } from 'next/navigation';
import { Crumbs, EmptyState, Title } from '../ui/Display';
import { Segmented } from '../ui/Fields';
import { useToast } from '../feedback/Feedback';
import ItemLinks from '../lista/ItemLinks';
import ListFilterSelects, { filteredEmptyText } from '../lista/ListFilterSelects';
import { BoughtMark, PrintCell, ReadOnlyItemCells, RoomTableHead } from '../lista/TableParts';
import ProductClientNotesEditor from '../lista/ProductClientNotesEditor';
import ProfileNotes from '../lista/ProfileNotes';
import PrintBar from '../lista/PrintBar';
import PrintSheet from '../lista/PrintSheet';
import usePrintSelection from '../lista/usePrintSelection';
import { ListNote, ListSignature } from '../lista/ListFooter';
import { splitTitle } from '@/lib/format';
import { matchesFilters, useListFilters } from '@/lib/category-filter';
import { SAVE_FAILED_DETAIL } from '@/lib/messages';
import useMounted from '@/lib/use-mounted';
import { setClientPurchase, saveClientNotes } from './actions';

export default function ClientShoppingList({ list }) {
  return <ListContent key={list.id} list={list} />;
}

function ListContent({ list }) {
  const [filter, setFilter] = useState('all');
  const filters = useListFilters(list.rooms);
  const print = usePrintSelection(list.rooms); // Unfiltered rooms: the selection survives filters.
  const [pendingIds, setPendingIds] = useState(new Set());
  const pending = useRef(new Set());
  const mounted = useMounted();
  const router = useRouter();
  const toast = useToast();
  const [title, emphasis] = splitTitle(list.name);

  const purchase = async (productId, bought) => {
    if (pending.current.has(productId)) return;
    pending.current.add(productId);
    setPendingIds(new Set(pending.current));
    try {
      const result = await setClientPurchase(list.id, productId, bought);
      if (!mounted.current) return;
      if (result.ok) {
        toast(bought ? 'Marcado como comprado' : 'Voltou para pendentes');
        router.refresh();
      } else toast(result.detail, 'err');
    } catch (failure) {
      if (!mounted.current) return;
      unstable_rethrow(failure);
      toast(SAVE_FAILED_DETAIL, 'err');
    } finally {
      pending.current.delete(productId);
      if (mounted.current) setPendingIds(new Set(pending.current));
    }
  };
  const notes = async (productId, value) => {
    const result = await saveClientNotes(list.id, productId, value);
    if (mounted.current && result.ok) router.refresh();
    return result;
  };
  const matches = (product) => matchesFilters(product, filter, filters);
  const visibleCount = list.rooms.reduce((total, room) => total + room.products.filter(matches).length, 0);
  return <div className="listdoc">
    <Crumbs items={[{ href: '/minhas-listas', label: 'Minhas listas' }, { label: list.name }]} />
    <header style={{ paddingTop: 18 }}><h1><Title em={emphasis}>{title}</Title></h1>
      {list.description && <p className="meta">{list.description}</p>}
    </header>
    {list.stats.totalProducts > 0 ? <>
      <div className="listbar"><Segmented label="Mostrar itens" value={filter} onChange={setFilter} options={[
        { value: 'all', label: 'Todos', count: list.stats.totalProducts },
        { value: 'pending', label: 'Pendentes', count: list.stats.pendingProducts },
        { value: 'done', label: 'Comprados', count: list.stats.boughtProducts },
      ]} />
        <ListFilterSelects filters={filters} /></div>
      {list.rooms.filter((room) => room.products.length).map((room) => {
        const shown = { ...room, products: room.products.filter(matches) };
        return <section key={room.id} hidden={!shown.products.length}>
        <div className="roomhead"><h2>{room.name}</h2><span>{room.products.filter((product) => product.bought).length} de {room.products.length} comprados</span></div>
        <div className="tbl view"><table>
          <RoomTableHead roomName={room.name} selected={print.isRoomSelected(shown)} onSelect={() => print.toggleRoom(shown)} notesLabel="Opções e observações" />
          <tbody>{room.products.map((product) => <tr key={product.id} hidden={!matches(product)} className={product.bought ? 'done' : ''}>
            <PrintCell name={product.name} selected={print.selected.has(product.id)} onSelect={() => print.toggle(product.id)} />
            <td className="ck">{list.canEdit
              ? <input type="checkbox" className="check" checked={product.bought} disabled={pendingIds.has(product.id)}
                aria-label={`Comprado: ${product.name}`} onChange={(event) => purchase(product.id, event.target.checked)} />
              : <BoughtMark bought={product.bought} />}</td>
            <ReadOnlyItemCells product={product} />
            <td><ItemLinks links={product.links} empty="Opções em breve" />
              {product.notes && <p className="meta"><b>Nota interna:</b> {product.notes}</p>}
              {list.canEdit && <ProductClientNotesEditor productId={product.id} productName={product.name} clientId={list.clientId}
                clientNotes={product.clientNotes.find((note) => note.clientId === list.clientId)?.text ?? ''}
                onSave={(value) => notes(product.id, value)} />}
              <ProfileNotes productName={product.name}
                notes={list.canEdit ? product.clientNotes.filter((note) => note.clientId !== list.clientId) : product.clientNotes} />
            </td>
          </tr>)}</tbody>
        </table></div>
        </section>;
      })}
      {!visibleCount && <p className="filtered-empty">{filteredEmptyText(filters.hasActiveFilter, filter)}</p>}
    </> : <EmptyState icon="bag" title="Esta lista ainda não tem produtos" text="O escritório está preparando sua seleção." />}
    <PrintBar count={print.selected.size} onPrint={() => window.print()} onClear={print.clear} />
    <PrintSheet title={list.name} rooms={list.rooms} selected={print.selected} />
    <ListNote /><ListSignature signature={list.signature} />
  </div>;
}
