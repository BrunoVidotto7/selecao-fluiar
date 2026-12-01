# Enviar lista por e-mail

Data: 2026-12-01. Estado: aprovado pelo usuário; implementação não iniciada.

## Intenção

Hoje a arquiteta só consegue copiar o link da lista e enviá-lo por conta própria. A mudança adiciona um botão "Enviar por e-mail" que manda o link da lista direto para o e-mail cadastrado dos clientes escolhidos, sem passar pelo programa de e-mail dela.

## Objetivos

- Botão "Enviar por e-mail" na seção "Compartilhar lista" (`ui/nextjs/components/lista/ShareControls.js`).
- A arquiteta escolhe os destinatários entre os clientes relacionados à lista: o dono da lista e os perfis com acesso (`members`, EDITOR ou READER).
- Indicação discreta de carregamento ("Enviando e-mail…") durante o envio.

## Fora do escopo

- Enviar o conteúdo da lista (ambientes, produtos, preços) no corpo do e-mail.
- Convidar automaticamente quem ainda não tem conta.
- Histórico de envios e limite de reenvios.

## Abordagens consideradas

1. **API envia na hora (escolhida).** Endpoint novo envia pelo `EmailService` existente e só responde depois do envio. A arquiteta sabe se deu certo ou não.
2. **Envio em segundo plano** (como a redefinição de senha). Resposta mais rápida, mas a falha só aparece no log; a arquiteta não fica sabendo.
3. **Link `mailto:`**. Sem mudar a API, mas depende do programa de e-mail da arquiteta e continua manual.

## Decisões do usuário

- O e-mail é enviado mesmo quando o cliente ainda não tem conta; ao abrir o link ele cai na tela de login (o acesso continua exigindo conta, criada só por convite).
- Destinatários selecionáveis, apenas entre o dono da lista e os perfis com acesso.
- Envio síncrono com indicação "Enviando e-mail…".

## Tela

Na seção "Compartilhar lista", abaixo do link:

```
Link da lista  [ https://.../l/abc123            ]
Enviar para
  [x] Maria Souza (perfil principal)
  [ ] João Souza
  [ ] Ana Lima
[Copiar link] [Gerar novo link] [Enviar por e-mail]
                 durante o envio -> [Enviando e-mail…] desativado
```

- Caixas de seleção, com o dono já marcado. Os dados vêm de `list.clientId`/`list.clientName` e `list.members` (já presentes em `ListDetailResponse`).
- Sucesso: toast "Lista enviada por e-mail.". Erro: toast com o `detail` da API.
- Durante o envio os botões da seção ficam desativados (mesmo controle `busy` usado por copiar/gerar link).

## API

- `POST /api/lists/{id}/share-email`, corpo `{ "clientIds": ["<uuid>", ...] }`, resposta 204. Apenas ADMIN (mesmo acesso do `share-token`).
- Validação: pelo menos um `clientId` (`ErrorMessages.LIST_EMAIL_RECIPIENTS_REQUIRED`). A mensagem fica só na API: a tela desativa o botão sem seleção e nunca a mostra. IDs repetidos são ignorados.
- Lista de outro escritório: 404. `clientId` que não seja o dono nem membro da lista: 404.
- Leitura da lista e dos destinatários em transação; o envio acontece depois, fora da transação (mesmo padrão de `InvitationService.invite`).
- E-mail em texto simples no `EmailService`, no estilo do convite. Assunto: "Lista de compras — {nome da lista}". Corpo: quem enviou, o escritório, o nome da lista e o link `{frontendUrl}/l/{shareToken}`.
- Falha do servidor de e-mail: já tratada por `GlobalExceptionHandler` (`MailException` -> `EMAIL_NOT_SENT`).
- Log: `officeId`, `listId` e quantidade de destinatários; nunca os e-mails.

## Decisões do builder (validadas na conversa)

- Os e-mails saem numa única chamada ao servidor de e-mail (uma conexão para todos os destinatários), para não estourar o tempo de espera da tela. Se algum falhar, a arquiteta vê o erro e quem já recebeu não é avisado. Aceitável para listas com poucos perfis.
- Sem histórico de envios e sem limite de reenvios.

## Deixado para o builder

- Nomes internos (método do serviço, DTO do pedido, texto exato do corpo do e-mail), seguindo as convenções de `api/AGENTS.md` e `ui/AGENTS.md`.
- Testes: integração na API (sucesso, sem destinatários, cliente fora da lista, outro escritório -> 404, READER/CLIENT não pode enviar) e Vitest no `ShareControls` (seleção, carregamento, sucesso, erro).
