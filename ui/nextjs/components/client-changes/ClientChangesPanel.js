'use client';
import { useTransition } from 'react';
import { useRouter } from 'next/navigation';
import Link from 'next/link';
import { formatDateTime, plural } from '@/lib/format';
import Button from '../ui/Button';

const CATEGORIES = [
  ['purchaseMarkedCount', 'compra marcada', 'compras marcadas'],
  ['purchaseUnmarkedCount', 'compra desmarcada', 'compras desmarcadas'],
  ['notesChangedCount', 'observação alterada', 'observações alteradas'],
  ['notesRemovedCount', 'observação removida', 'observações removidas'],
];

export default function ClientChangesPanel({ result }) {
  const router = useRouter();
  const [pending, startTransition] = useTransition();
  return <section className="card client-changes-panel" aria-labelledby="client-changes-title">
    <div className="card-head"><h2 id="client-changes-title" className="sec">Alterações dos perfis</h2>
      {result.ok && <span>{plural(result.data.pendingListCount, 'lista com novidades', 'listas com novidades')}</span>}
    </div>
    {!result.ok ? <div className="client-changes-message">
      <p role="alert">{result.detail}</p>
      <Button variant="ghost" disabled={pending}
        onClick={() => startTransition(() => router.refresh())}>Tentar novamente</Button>
    </div> : <>
      {result.data.items.length ? <ul className="rows">{result.data.items.map((item) => <li key={item.listId} className="client-change-summary">
        <div><strong>{item.clientName}</strong><p>{item.listName}</p>
          <p>{plural(item.changedProductCount, 'produto alterado', 'produtos alterados')}</p>
          {item.authorNames?.length > 0 && <p>Por {item.authorNames.join(', ')}</p>}
          <ul className="client-change-types">{CATEGORIES.filter(([key]) => item[key] > 0).map(([key, one, many]) =>
            <li key={key}>{plural(item[key], one, many)}</li>)}</ul>
          <time dateTime={item.lastChangedAt}>{formatDateTime(item.lastChangedAt)}</time>
        </div>
        <Button variant="ghost" href={`/listas/${item.listId}`}>Abrir lista</Button>
      </li>)}</ul> : <p className="client-changes-message">{result.data.pendingListCount === 0
        ? 'Tudo em dia! Você já viu as alterações dos seus perfis.'
        : 'Não há alterações nesta página.'}</p>}
      {(result.data.page > 0 || (result.data.page + 1) * result.data.pageSize < result.data.pendingListCount) &&
        <nav aria-label="Páginas de alterações dos perfis" className="client-changes-pagination">
          {result.data.page > 0 && <><Link href="/dashboard">Primeira página</Link>
            <Link href={`/dashboard?changesPage=${result.data.page - 1}`}>Anterior</Link></>}
          <span>Página {result.data.page + 1}</span>
          {(result.data.page + 1) * result.data.pageSize < result.data.pendingListCount &&
            <Link href={`/dashboard?changesPage=${result.data.page + 1}`}>Próxima</Link>}
        </nav>}
    </>}
  </section>;
}
