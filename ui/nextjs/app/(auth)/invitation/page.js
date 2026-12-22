import InvitationForm from '@/components/invitation/InvitationForm';
import Button from '@/components/ui/Button';
import { readLinkInfo, INVALID_LINK_DETAIL } from '@/lib/link-info.server';
import { isLinkToken } from '@/lib/route-input';

const INVITATION_FIELDS = ['email', 'clientName', 'officeName', 'invitedByName'];

export const metadata = { title: 'Aceitar convite' };

function InvalidInvitation() {
  return (
    <div className="sent" role="status">
      <h1>Convite <em>indisponível</em></h1>
      <p>{INVALID_LINK_DETAIL}</p>
      <p className="meta">Peça um novo convite ao escritório.</p>
      <Button href="/login">Voltar para o login</Button>
    </div>
  );
}

export default async function Page({ searchParams }) {
  const query = await searchParams;
  const token = query?.token;
  if (!isLinkToken(token)) return <InvalidInvitation />;

  const invitation = await readLinkInfo(`/api/auth/invitations/${token}`, INVITATION_FIELDS);
  if (!invitation) return <InvalidInvitation />;
  return <InvitationForm key={token} token={token} invitation={invitation} />;
}
