# Enviar lista por e-mail — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Botão "Enviar por e-mail" na seção "Compartilhar lista" que manda o link da lista para os perfis escolhidos (perfil principal e membros da lista).

**Architecture:** Endpoint novo `POST /api/lists/{id}/share-email` atendido por um serviço novo `ListEmailService`, que lê lista e destinatários dentro de uma transação e envia os e-mails depois, fora dela, pelo `EmailService` existente (mesmo padrão de `InvitationService.invite`). Na UI, uma Server Action nova chama o endpoint e `ShareControls` ganha caixas de seleção e o botão.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Mail (`JavaMailSender` já mockado em `ApiIntegrationTest`); Next.js 15, React 19, Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-01-enviar-lista-por-email-design.md`

## Global Constraints

- Texto visível ao usuário em pt-BR; código, endpoints e campos JSON em inglês.
- Contrato aprovado: `POST /api/lists/{id}/share-email`, corpo `{ "clientIds": ["<uuid>", ...] }`, resposta `204`. Só ADMIN (já garantido por `SecurityConfig`: `/api/**` exige ADMIN).
- Lista de outro escritório ou `clientId` que não seja o perfil principal nem membro da lista: `404`. Nenhum e-mail sai se algum ID for inválido.
- Falha de SMTP: já tratada por `GlobalExceptionHandler` (`MailException` -> 500 com `ErrorMessages.EMAIL_NOT_SENT`). Não criar outro tratamento.
- Log com `officeId`, `listId` e quantidade de destinatários; nunca e-mails ou nomes.
- Sem dependência nova, sem migration, sem histórico de envios, sem limite de reenvio.
- Não fazer commit (regra do projeto: só quando o usuário pedir). Rodar `./mvnw verify` em `api/` e `npm test && npm run lint` em `ui/nextjs/` antes de concluir.

## Review Focus

1. Cliente sem conta: o e-mail sai normalmente (os clientes criados com `createClient` nos testes não têm conta; o teste de sucesso da Task 1 cobre).
2. Pedido misturando um ID válido e um de fora da lista: `404` e nenhum e-mail enviado a ninguém (Task 1, `profileOutsideTheListIsNotFoundAndNothingIsSent`).
3. IDs repetidos: um e-mail só por perfil (Task 1, `repeatedProfileReceivesOneEmail`).
4. Duplo clique durante o envio: uma chamada só (Task 2, `a second click while sending sends once`).
5. Falha no envio: toast com o `detail` da API e botões liberados de novo (Task 2, `a failed send shows the API detail and enables the buttons again`).

---

### Task 1: API — endpoint e envio

**Files:**
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ListEmailRequest.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/service/ListEmailService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/EmailService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/controller/ShoppingListController.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ListEmailControllerTest.java` (extends `support/ApiIntegrationTest`)

**Interfaces:**
- Produces (contrato HTTP usado pela Task 2): `POST /api/lists/{id}/share-email`, corpo `{ "clientIds": [uuid] }`, `204`; `400` com `errors.clientIds`; `404`; `500` com `EMAIL_NOT_SENT`.
- `public record ListEmailRequest(@NotEmpty(message = ErrorMessages.LIST_EMAIL_RECIPIENTS_REQUIRED) List<@NotNull UUID> clientIds)`
- `ErrorMessages.LIST_EMAIL_RECIPIENTS_REQUIRED = "Escolha pelo menos um perfil."`
- `ListEmailService.send(UUID adminId, UUID officeId, UUID listId, ListEmailRequest request): void`
- `EmailService.sendShoppingList(String to, String clientName, String senderName, String officeName, String listName, String listLink): void`

- [ ] **Step 1: Escrever os testes que falham** em `ListEmailControllerTest`. Use os helpers da base: `createAdmin`, `createClient(session, name, email)`, `createList`, `addMember`, `createClientAccount`, `lastEmailTo`, `emailsTo`, `bearer`, `json`, e um helper local `requestSend(TestSession, UUID listId, Object body)` que faz `POST /api/lists/{id}/share-email` com JSON. O `shareToken` vem de `GET /api/lists/{id}` (`$.shareToken`).
  - `sendsTheListLinkToEachChosenProfile`: Paula (admin), perfil principal `sergio@example.com`, membro READER `helena@example.com`; corpo `{"clientIds":[sergio, helena]}` -> `204`; para cada um, `lastEmailTo(email).getSubject()` é `"Lista de compras — " + LIST_NAME` e o texto contém `"/l/" + shareToken`, o nome da Paula e o nome do escritório.
  - `repeatedProfileReceivesOneEmail`: `{"clientIds":[sergio, sergio]}` -> `204`; `emailsTo("sergio@example.com")` tem tamanho 1.
  - `requiresAtLeastOneProfile`: `{"clientIds":[]}` e `{}` -> `400`, `$.errors.clientIds` igual a `"Escolha pelo menos um perfil."`; `verify(mailSender, never()).send(any(SimpleMailMessage.class))`.
  - `profileOutsideTheListIsNotFoundAndNothingIsSent`: cliente do mesmo escritório fora da lista; `{"clientIds":[sergio, outsider]}` -> `404`; nenhum `send`.
  - `listOfAnotherOfficeIsNotFound`: Marina (outro escritório) envia para a lista da Paula -> `404`; nenhum `send`.
  - `clientAccountCannotSend`: conta CLIENT do perfil principal -> `403`.
  - `mailFailureReportsEmailNotSent`: `doThrow(new MailSendException("x")).when(mailSender).send(any(SimpleMailMessage.class))` -> `500`, `$.detail` igual a `ErrorMessages.EMAIL_NOT_SENT`.

- [ ] **Step 2: Rodar e ver falhar**
  Run (em `api/`): `./mvnw test -Dtest=ListEmailControllerTest`
  Expected: falha de compilação (`ListEmailRequest`/endpoint inexistentes) ou `404`/`405` nos testes.

- [ ] **Step 3: Implementar.**
  - `ListEmailRequest` com a assinatura acima.
  - `EmailService.sendShoppingList` com este texto exato:
    - Assunto: `"Lista de compras — %s"` (nome da lista).
    - Corpo:
      ```
      Olá, %s.

      %s, do escritório %s, enviou a lista de compras "%s" para você na Seleção Fluiar.

      Abra a lista neste link (é preciso entrar com a sua conta):
      %s
      ```
      (nome do cliente, nome de quem enviou, escritório, nome da lista, link)
  - `ListEmailService` (`@Service`), com `@Transactional(propagation = Propagation.NOT_SUPPORTED)` em `send`. Dentro de `transactionTemplate.execute(...)`: carregar a lista com `ShoppingListRepository.findInOffice(listId, officeId)` (`orElseThrow(ApiException::notFound)`); para cada ID distinto de `request.clientIds()` (manter a ordem, ex.: `LinkedHashSet`), `list.profileOf(clientId).orElseThrow(ApiException::notFound)`; ler o nome do escritório (`OfficeRepository.findById`) e de quem envia (`UserRepository.findById(adminId)`); montar o link `frontendUrl + "/l/" + list.getShareToken()` (`AppProperties.frontendUrl()`). Devolver um record privado com os destinatários (e-mail + nome) e os dados comuns. Fora da transação, chamar `emailService.sendShoppingList` para cada destinatário, um por vez, e depois `log.info("list email result=sent officeId={} listId={} recipients={}", ...)`.
  - `ShoppingListController`: injetar `ListEmailService` e adicionar
    `@PostMapping("/{id}/share-email") @ResponseStatus(HttpStatus.NO_CONTENT) public void sendListByEmail(@CurrentOfficeId UUID officeId, @CurrentUserId UUID userId, @PathVariable UUID id, @Valid @RequestBody ListEmailRequest request)` chamando só `listEmailService.send(userId, officeId, id, request)`.

- [ ] **Step 4: Rodar e ver passar**
  Run: `./mvnw test -Dtest=ListEmailControllerTest` -> PASS. Depois `./mvnw verify` -> BUILD SUCCESS.

---

### Task 2: UI — seleção de perfis e botão

**Files:**
- Modify: `ui/nextjs/components/lista/actions.js`
- Modify: `ui/nextjs/components/lista/actions.test.js`
- Modify: `ui/nextjs/components/lista/ShareControls.js`
- Modify: `ui/nextjs/components/lista/ShareControls.test.js`
- Modify: `ui/nextjs/components/lista/ShoppingList.js:119`

**Interfaces:**
- Consumes: contrato HTTP da Task 1.
- Produces: `export async function sendListByEmail(listId: string, clientIds: string[]): Promise<ActionResult<undefined>>` em `actions.js`.
- `ShareControls` props: `{ listId: string, shareToken: string, principal: { clientId: string, clientName: string }, members: { clientId: string, clientName: string }[] }`. Em `ShoppingList.js`: `principal={{ clientId: list.clientId, clientName: list.clientName }} members={list.members}`.

- [ ] **Step 1: Escrever os testes que falham.**
  - `actions.test.js`, no estilo dos testes de `rotateShareToken`: `sendListByEmail` com IDs válidos faz `POST /api/lists/{id}/share-email` com `body: { clientIds }`; com `listId` ou algum `clientId` inválido devolve `{ ok: false, status: 400 }` sem chamar a API.
  - `ShareControls.test.js`: mockar `sendListByEmail` junto de `rotateShareToken`; `viewOf` passa `principal` (`LIST.clientId`/`LIST.clientName`) e um membro (`{ clientId: '<uuid>', clientName: 'Helena' }`); atualizar o teste de render no servidor para passar as mesmas props.
    - `the principal profile starts selected and members start unselected`: checkbox com nome `` `${LIST.clientName} (perfil principal)` `` marcado; checkbox `Helena` desmarcado.
    - `sending emails the selected profiles with a subtle loading label`: marcar Helena, clicar "Enviar por e-mail" com promessa adiada; `sendListByEmail` chamado uma vez com `(LIST.id, [LIST.clientId, helenaId])`; aparece botão "Enviando e-mail…" desativado e "Copiar link"/"Gerar novo link" desativados; resolver `{ ok: true }` em `act()` -> toast "Lista enviada por e-mail." e botão "Enviar por e-mail" ativo.
    - `sending is disabled when no profile is selected`: desmarcar o perfil principal -> "Enviar por e-mail" desativado.
    - `a failed send shows the API detail and enables the buttons again`: resolver `{ ok: false, detail: 'Não conseguimos enviar o e-mail.' }` -> toast com esse texto; botões ativos.
    - `a second click while sending sends once`: dois cliques antes de resolver -> uma chamada.

- [ ] **Step 2: Rodar e ver falhar**
  Run (em `ui/nextjs/`): `npx vitest run components/lista/ShareControls.test.js components/lista/actions.test.js`
  Expected: FAIL (`sendListByEmail` não existe, checkboxes ausentes).

- [ ] **Step 3: Implementar.**
  - `sendListByEmail` em `actions.js`: `actionResult`, valida `isUuid(listId)` e `Array.isArray(clientIds) && clientIds.every(isUuid)` (senão `ApiError(HTTP_BAD_REQUEST, INVALID_INPUT_DETAIL)`), chama `apiRequest(..., { method: 'POST', body: { clientIds } })`. Sem `revalidateWorkspaceData` (nada muda nos dados).
  - `ShareControls`: estado com os IDs selecionados, começando com o perfil principal. Abaixo do campo do link, um grupo "Enviar para" (`fieldset`/`legend` ou título com `role="group"`) com um `<label className="checkrow"><input type="checkbox" className="check" .../> nome</label>` por perfil: o principal com o sufixo " (perfil principal)" e depois os membros na ordem recebida. Botão `<Button variant="ghost" size="sm">` "Enviar por e-mail" depois de "Gerar novo link"; desativado quando `busy` ou sem seleção. Durante o envio, reusar o mesmo `pending`/`busy` de copiar e gerar link (os três botões ficam desativados) e trocar só o texto do botão de envio para "Enviando e-mail…" (com `busy` no `Button`). Sucesso: `toast('Lista enviada por e-mail.')`. `ok: false`: `toast(result.detail, 'err')`. Exceção: `unstable_rethrow(error)` e `toast('Não conseguimos enviar o e-mail. Tente novamente.', 'err')`, como em `requestRotation`. Respeitar `mounted.current` como o código atual.
  - `ShoppingList.js:119`: passar `principal` e `members`.

- [ ] **Step 4: Rodar e ver passar**
  Run: `npx vitest run components/lista` -> PASS. Depois `npm test && npm run lint` -> sem falhas (os dois avisos `no-img-element` são esperados).
