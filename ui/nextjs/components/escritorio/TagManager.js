'use client';
import { useState } from 'react';
import { useRouter, unstable_rethrow } from 'next/navigation';
import Button from '../ui/Button';
import { TextInput } from '../ui/Fields';
import useApiForm from '../forms/useApiForm';
import { useConfirm, useToast } from '../feedback/Feedback';
import { TAG_NAME_RULE } from '@/lib/validation';
import { createTag, deleteTag, renameTag } from './actions';

const NEW_NAME = 'new-tag-name';
const DELETE_FAILED_DETAIL = 'Não conseguimos apagar agora. Tente novamente.';

const countLabel = (count) => (count === 1 ? '1 produto' : `${count} produtos`);

function deleteText(tag) {
  const question = `Apagar a tag ${tag.name}?`;
  return tag.productCount > 0
    ? `${question} ${countLabel(tag.productCount)} ${tag.productCount === 1 ? 'continua' : 'continuam'} com ela, mas ela some dos filtros.`
    : question;
}

function AddTagForm() {
  const router = useRouter();
  const f = useApiForm({
    initial: { [NEW_NAME]: '' },
    rules: { [NEW_NAME]: TAG_NAME_RULE },
    fieldMap: { name: NEW_NAME },
    action: (values) => createTag({ name: values[NEW_NAME] }),
    onSuccess: (data, submitted, { toast }) => {
      f.setValues((current) => (current[NEW_NAME] === submitted[NEW_NAME] ? { [NEW_NAME]: '' } : current));
      toast('Tag adicionada.');
      router.refresh();
    },
  });
  return (
    <form className="form" onSubmit={f.submit} noValidate>
      <TextInput label="Nova tag" {...f.field(NEW_NAME)} />
      <div className="btns"><Button type="submit" busy={f.busy}>{f.busy ? 'Adicionando…' : 'Adicionar'}</Button></div>
    </form>
  );
}

function RenameTagForm({ tag, onDone }) {
  const router = useRouter();
  const key = `tag-${tag.id}-name`;
  const f = useApiForm({
    initial: { [key]: tag.name },
    rules: { [key]: TAG_NAME_RULE },
    fieldMap: { name: key },
    action: (values) => renameTag(tag.id, { name: values[key] }),
    onSuccess: (data, submitted, { toast }) => {
      toast('Tag renomeada.');
      router.refresh();
      onDone();
    },
  });
  return (
    <form className="form" onSubmit={f.submit} noValidate>
      <TextInput label="Nome da tag" {...f.field(key)} />
      <div className="btns">
        <Button type="submit" busy={f.busy}>{f.busy ? 'Salvando…' : 'Salvar'}</Button>
        <Button variant="ghost" onClick={onDone}>Cancelar</Button>
      </div>
    </form>
  );
}

function TagRow({ tag }) {
  const [editing, setEditing] = useState(false);
  const confirm = useConfirm();
  const toast = useToast();
  const router = useRouter();

  const askDelete = () => confirm({
    title: `Apagar ${tag.name}?`,
    text: deleteText(tag),
    confirmLabel: 'Apagar tag',
    onConfirm: async () => {
      try {
        const result = await deleteTag(tag.id);
        if (!result.ok) {
          toast(result.detail, 'err');
          return;
        }
        toast('Tag apagada.');
        router.refresh();
      } catch (error) {
        unstable_rethrow(error);
        toast(DELETE_FAILED_DETAIL, 'err');
      }
    },
  });

  if (editing) return <li><RenameTagForm tag={tag} onDone={() => setEditing(false)} /></li>;
  return (
    <li>
      <div className="office-person">
        <strong>{tag.name}</strong>
        {tag.productCount > 0 && <span className="meta">{countLabel(tag.productCount)}</span>}
      </div>
      <Button variant="text" size="sm" icon="edit" aria-label={`Renomear ${tag.name}`} onClick={() => setEditing(true)}>Renomear</Button>
      <Button variant="text-danger" size="sm" icon="trash" aria-label={`Apagar ${tag.name}`} onClick={askDelete}>Apagar</Button>
    </li>
  );
}

export default function TagManager({ tags }) {
  return (
    <div className="settings">
      <section className="card setsec" aria-labelledby="tags-title">
        <div className="about">
          <h2 className="sec" id="tags-title">Tags</h2>
          <p>Identificam características opcionais dos produtos e aparecem como filtro nas listas.</p>
        </div>
        <div>
          <ul className="rows office-rows">
            {tags.map((tag) => <TagRow key={tag.id} tag={tag} />)}
          </ul>
          <AddTagForm />
        </div>
      </section>
    </div>
  );
}
