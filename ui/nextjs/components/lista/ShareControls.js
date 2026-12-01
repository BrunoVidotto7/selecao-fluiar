'use client';
import { useEffect, useRef, useState } from 'react';
import { unstable_rethrow, useRouter } from 'next/navigation';
import Button from '../ui/Button';
import { TextInput } from '../ui/Fields';
import { useConfirm, useToast } from '../feedback/Feedback';
import { rotateShareToken, sendListByEmail } from './actions';

const COPY_FAILED_DETAIL = 'Não conseguimos copiar automaticamente. Selecione o link e copie manualmente.';
const ROTATION_FAILED_DETAIL = 'Não conseguimos gerar um novo link. Tente novamente.';
const EMAIL_FAILED_DETAIL = 'Não conseguimos enviar o e-mail. Tente novamente.';
const ROTATION_WARNING = 'O link anterior deixará de funcionar. Envie o novo link ao perfil após a alteração.';

/** @param {{ listId: string, shareToken: string, principal: { clientId: string, clientName: string }, members: { clientId: string, clientName: string }[] }} props */
export default function ShareControls({ listId, shareToken, principal, members }) {
  return <ShareControlsContent key={listId} listId={listId} shareToken={shareToken} principal={principal} members={members} />;
}

function ShareControlsContent({ listId, shareToken, principal, members }) {
  const confirm = useConfirm();
  const toast = useToast();
  const router = useRouter();
  const mounted = useRef(true);
  const pending = useRef(false);
  const [busy, setBusy] = useState(false);
  const [sending, setSending] = useState(false);
  const [selected, setSelected] = useState(() => new Set([principal.clientId]));
  const [origin, setOrigin] = useState('');
  const [localToken, setLocalToken] = useState(null);
  const token = localToken ?? shareToken;
  const currentOwnership = useRef({ localToken, token });
  const url = `${origin}/l/${token}`;

  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);

  // Confirmation must use the currently owned token.
  useEffect(() => {
    currentOwnership.current = { localToken, token };
  }, [localToken, token]);

  // Keep the returned token until refreshed props acknowledge it.
  useEffect(() => {
    if (!busy && shareToken === localToken) setLocalToken(null);
  }, [busy, shareToken, localToken]);

  const copy = async () => {
    if (pending.current) return;
    pending.current = true;
    setBusy(true);
    const browserOrigin = window.location.origin;
    setOrigin(browserOrigin);
    try {
      if (window.isSecureContext === false || !navigator.clipboard?.writeText) {
        toast(COPY_FAILED_DETAIL, 'err');
        return;
      }
      await navigator.clipboard.writeText(`${browserOrigin}/l/${token}`);
      if (mounted.current) toast('Link copiado.');
    } catch {
      if (mounted.current) toast(COPY_FAILED_DETAIL, 'err');
    } finally {
      pending.current = false;
      if (mounted.current) setBusy(false);
    }
  };

  const toggleProfile = (clientId) => setSelected((current) => {
    const next = new Set(current);
    if (!next.delete(clientId)) next.add(clientId);
    return next;
  });

  const sendEmail = async () => {
    if (pending.current) return;
    pending.current = true;
    setBusy(true);
    setSending(true);
    try {
      const result = await sendListByEmail(listId, chosen);
      if (!mounted.current) return;
      if (result.ok) toast('Lista enviada por e-mail.');
      else toast(result.detail, 'err');
    } catch (error) {
      if (mounted.current) {
        unstable_rethrow(error);
        toast(EMAIL_FAILED_DETAIL, 'err');
      }
    } finally {
      pending.current = false;
      if (mounted.current) {
        setBusy(false);
        setSending(false);
      }
    }
  };

  const requestRotation = () => {
    if (pending.current) return;
    setOrigin(window.location.origin);
    confirm({
      title: 'Gerar novo link?',
      text: ROTATION_WARNING,
      confirmLabel: 'Gerar novo link',
      onConfirm: async () => {
        if (!mounted.current || pending.current) return;
        const { localToken: previousLocalToken, token: currentToken } = currentOwnership.current;
        pending.current = true;
        setBusy(true);
        setLocalToken(currentToken);
        try {
          const result = await rotateShareToken(listId);
          if (!mounted.current) return;
          if (!result.ok) {
            setLocalToken(previousLocalToken);
            toast(result.detail, 'err');
            return;
          }
          setLocalToken(result.data.shareToken);
          toast('Novo link gerado. O link anterior deixou de funcionar.');
          router.refresh();
        } catch (error) {
          if (mounted.current) {
            unstable_rethrow(error);
            setLocalToken(previousLocalToken);
            toast(ROTATION_FAILED_DETAIL, 'err');
          }
        } finally {
          pending.current = false;
          if (mounted.current) setBusy(false);
        }
      },
    });
  };

  const profiles = [
    { clientId: principal.clientId, label: `${principal.clientName} (perfil principal)` },
    ...members.map(({ clientId, clientName }) => ({ clientId, label: clientName })),
  ];
  const chosen = profiles.filter((profile) => selected.has(profile.clientId)).map((profile) => profile.clientId);

  return (
    <section aria-label="Compartilhar lista" style={{ marginTop: 18 }}>
      <TextInput id={`list-link-${listId}`} label="Link da lista" value={url} readOnly
        hint="O acesso exige login e permissão para esta lista."
        onFocus={(event) => event.target.select()} onClick={(event) => event.currentTarget.select()} />
      <fieldset style={{ border: 0, padding: 0, margin: '12px 0 0' }}>
        <legend className="meta">Enviar para</legend>
        {profiles.map((profile) => (
          <label key={profile.clientId} className="checkrow">
            <input type="checkbox" className="check" checked={selected.has(profile.clientId)}
              onChange={() => toggleProfile(profile.clientId)} />
            {profile.label}
          </label>
        ))}
      </fieldset>
      <div className="listbar">
        <div className="btns">
          <Button variant="ghost" size="sm" disabled={busy} onClick={copy}>Copiar link</Button>
          <Button variant="ghost" size="sm" disabled={busy} onClick={requestRotation}>Gerar novo link</Button>
          <Button variant="ghost" size="sm" busy={sending} disabled={busy || chosen.length === 0} onClick={sendEmail}>
            {sending ? 'Enviando e-mail…' : 'Enviar por e-mail'}
          </Button>
        </div>
      </div>
    </section>
  );
}
