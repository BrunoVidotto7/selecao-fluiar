import ItemLinks from './ItemLinks';
import { BoughtMark, PrintCell, ReadOnlyItemCells, RoomTableHead } from './TableParts';
import ProfileNotes from './ProfileNotes';

// Client preview without purchase controls, with print selection.
/**
 * @param {{ rooms: { id?: string, name: string, products: { id?: string, name: string, quantity: number, unit?: string, bought: boolean, imageUrl: string | null, category: { group: string, name: string }, tags?: { id: string, name: string }[], clientNotes: { clientId: string, clientName: string, text: string }[], unitPrice?: number | null, notes?: string | null, links: { url: string, note: string | null }[] }[] }[],
 *   selected: Set<string>, onSelect: (id: string) => void, onSelectRoom: (room: object) => void, isRoomSelected: (room: object) => boolean }} props
 */
export default function ClientView({ rooms, selected, onSelect, onSelectRoom, isRoomSelected }) {
  return rooms.filter((r) => r.products.length).map((r, roomIndex) => (
    <div key={r.id ?? roomIndex}>
      <h2>{r.name}</h2>
      <div className="tbl view">
        <table>
          <RoomTableHead roomName={r.name} selected={isRoomSelected(r)} onSelect={() => onSelectRoom(r)} notesLabel="Opções e observações" />
          <tbody>
            {r.products.map((it, productIndex) => (
              <tr key={it.id ?? productIndex} className={it.bought ? 'done' : ''}>
                <PrintCell name={it.name} selected={selected.has(it.id)} onSelect={() => onSelect(it.id)} />
                <td className="ck"><BoughtMark bought={it.bought} /></td>
                <ReadOnlyItemCells product={it} />
                <td><ItemLinks links={it.links} empty="Opções em breve" />
                  {it.notes && <p className="meta"><b>Nota interna:</b> {it.notes}</p>}
                  <ProfileNotes notes={it.clientNotes} productName={it.name} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  ));
}
