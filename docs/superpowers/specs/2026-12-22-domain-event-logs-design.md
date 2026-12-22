# Logs de eventos de domínio — design

Data: 2026-12-22

## Intenção

Acompanhar os eventos centrais do sistema e o que o cliente está fazendo no dia a dia diretamente nos logs da API (Better Stack / `docker logs`). Hoje a API já registra autenticação, convites, categorias, tags, membros da lista, importação e sincronização de loja, mas operações centrais de negócio — clientes, listas, ambientes, produtos e ações do cliente na lista — passam sem rastro.

## Objetivos

1. Emitir logs estruturados em texto (`chave=valor`) via `log.info` para as ações do cliente: abrir lista, abrir link compartilhado, marcar/desmarcar compra e alterar/limpar observação em produto.
2. Emitir logs no mesmo formato para as operações administrativas centrais: CRUD de clientes, listas (incluindo rotação de link compartilhado), ambientes (incluindo reordenação), produtos (incluindo compra/quantidade via `PATCH`) e foto de produto.
3. Manter a correlação automática por `[requestId]` já fornecida pelo `RequestIdFilter`.

## Não-objetivos

- Adicionar métricas customizadas no Prometheus/Micrometer (fica apenas em logs).
- Mudar o formato de log para JSON ou alterar a configuração do Vector/Better Stack.
- Alterar contratos HTTP, JSON, schema do banco ou frontend.
- Adicionar a unidade de medida "Verba" (será tratada separadamente após esta tarefa).

## Anti-objetivos

- Vazar qualquer dado pessoal ou sensível nos logs: nunca registrar nome, e-mail, telefone, CPF, texto de observação do cliente, nomes/links de produtos ou valor do `shareToken`.
- Emitir log de sucesso quando a operação falhar por validação, conflito, falta de permissão ou recurso inexistente (404/403/400/409).

## Restrições

- Trabalho em branch limpo (`feat/domain-event-logs`) a partir de `origin/main` via worktree em `.worktrees/domain-event-logs`.
- Seguir as regras de `api/AGENTS.md` (sem PII nos logs, testes de integração estendendo `ApiIntegrationTest`).

## Abordagens consideradas

1. **`log.info` direto em cada serviço (escolhida):** cada serviço emite uma linha `log.info` no padrão `chave=valor` logo após a operação bem-sucedida, seguindo exatamente `AuthService`, `InvitationService`, `ProductCategoryService` e `ProductTagService`.
   - *Trade-off:* mais simples (KISS), sem abstração extra e consistente com o restante da API; o único limite é o log rodar antes do commit final da transação (rollback inesperado após a linha é raro, pois validações e conflitos ocorrem antes).
2. **Eventos Spring (`ApplicationEventPublisher`) + listener `@TransactionalEventListener(AFTER_COMMIT)`:** cada serviço publica um evento e um listener único escreve o log após o commit.
   - *Trade-off:* garante emissão estritamente pós-commit e centraliza a formatação, mas introduz nova camada, tipos de evento e uma convenção diferente do resto da API (além de exigir cuidado extra com `TransactionTemplate` em `ProductService`).

## Catálogo de eventos decidido

Todos os eventos usam `log.info` (SLF4J) e carregam apenas UUIDs, papel (`actor`/`role`) e sinalizadores booleanos/contagens.

### Ações do cliente (e abertura de lista)
- `ListActivityService.open`:
  - cliente: `list.opened actor=client officeId={} listId={} clientId={}`
  - admin *(decisão do agente)*: `list.opened actor=admin officeId={} listId={}`
- `ListAccessService.resolve`:
  - `list.share_link result=opened officeId={} listId={} userId={} role={}`
- `ClientShoppingListService.setPurchase`:
  - `product.purchase actor=client officeId={} listId={} productId={} clientId={} bought={} changed={}`
- `ClientShoppingListService.setClientNotes`:
  - `product.client_note actor=client officeId={} listId={} productId={} clientId={} cleared={} changed={}`

### Ações administrativas
- `ClientService`:
  - `create`: `client result=created officeId={} clientId={}`
  - `update`: `client result=updated officeId={} clientId={}`
  - `delete`: `client result=deleted officeId={} clientId={}`
- `ShoppingListService` *(mantendo `list.members` e `list.client_notes` existentes)*:
  - `create`: `list result=created officeId={} listId={} clientId={}`
  - `update`: `list result=updated officeId={} listId={} clientId={}`
  - `delete`: `list result=deleted officeId={} listId={}`
  - `rotateShareToken` *(decisão do agente)*: `list result=share_token_rotated officeId={} listId={}`
- `RoomService`:
  - `create`: `room result=created officeId={} listId={} roomId={}`
  - `rename`: `room result=renamed officeId={} listId={} roomId={}`
  - `delete`: `room result=deleted officeId={} listId={} roomId={}`
  - `reorder` *(decisão do agente)*: `room result=reordered officeId={} listId={} count={}`
- `ProductService` *(mantendo `product.tags` e `list.client_note` existentes)*:
  - `create`: `product result=created officeId={} listId={} roomId={} productId={} bought={}`
  - `update`: `product result=updated officeId={} listId={} roomId={} productId={} bought={}`
  - `updateStatus`:
    - quando `request.bought() != null`: `product.purchase actor=admin officeId={} listId={} productId={} bought={} changed={}`
    - quando `request.quantity() != null`: `product result=quantity_updated officeId={} listId={} productId={}`
  - `delete`: `product result=deleted officeId={} listId={} productId={}`
- `ProductImageService` *(decisão do agente)*:
  - `replace`: `product.image result=updated officeId={} listId={} productId={} imageId={}`
  - `delete`: `product.image result=deleted officeId={} listId={} productId={}`

## O que fica para a implementação

- Adicionar `Logger` e chamadas `log.info` nos 8 serviços listados, sempre após validação, lock e escrita bem-sucedida (nunca antes de verificações que podem lançar `ApiException`).
- Cobrir os novos eventos com testes de integração usando `OutputCaptureExtension` + `CapturedOutput` (no padrão de `DatabaseErrorLoggingTest`), validando formato/campos esperados, ausência de log em erros (ex.: 404/403/400) e ausência de PII (nome, e-mail, CPF, texto de nota, `shareToken`).
