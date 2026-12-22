import { ResetPasswordForm } from '@/components/auth/AuthForms';
import Button from '@/components/ui/Button';
import { readLinkInfo, INVALID_LINK_DETAIL } from '@/lib/link-info.server';
import { isLinkToken } from '@/lib/route-input';


export const metadata = { title: 'Nova senha' };

function InvalidResetLink() {
  return (
    <div className="sent" role="status">
      <h1>Link <em>indisponível</em></h1>
      <p>{INVALID_LINK_DETAIL}</p>
      <Button href="/recuperar-senha">Pedir novo link</Button>
    </div>
  );
}

export default async function Page({ searchParams }) {
  const query = await searchParams;
  const token = query?.token;
  if (!isLinkToken(token)) return <InvalidResetLink />;

  const info = await readLinkInfo(`/api/auth/password-resets/${token}`, ['email']);
  if (!info) return <InvalidResetLink />;
  return <ResetPasswordForm key={token} token={token} email={info.email} />;
}
