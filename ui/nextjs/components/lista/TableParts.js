// Table pieces shared by the administrative, preview and client shopping tables.
import { formatQuantity } from '@/lib/quantity';
import { priceText } from '@/lib/format';
import ProductThumb from './ProductThumb';
import ItemClassification from './ItemClassification';

export function RoomTableHead({ roomName, selected, onSelect, notesLabel }) {
  return (
    <thead><tr><th className="pr"><input type="checkbox" className="check" checked={selected}
      onChange={onSelect} aria-label={`Selecionar todos de ${roomName}`} /></th><th className="ck" aria-label="Comprado">✓</th><th className="qt">Qtd.</th><th className="it">Item</th><th>{notesLabel}</th></tr></thead>
  );
}

export function PrintCell({ name, selected, onSelect }) {
  return <td className="pr"><input type="checkbox" className="check" checked={selected} onChange={onSelect} aria-label={`Imprimir: ${name}`} /></td>;
}

export const BoughtMark = ({ bought }) => <span className={'mark ' + (bought ? 'on' : 'off')} role="img" aria-label={bought ? 'Comprado' : 'Ainda não comprado'} />;

export function ReadOnlyItemCells({ product }) {
  return (
    <>
      <td className="qt"><span className="ro-qty">{formatQuantity(product.quantity, product.unit)}</span></td>
      <td className="it"><div className="itm">
        <ProductThumb imageUrl={product.imageUrl} />
        <div className="txt"><span className="ro-name">{product.name}</span><ItemClassification category={product.category} tags={product.tags} />
          <span className="price">{priceText(product)}</span></div>
      </div></td>
    </>
  );
}
