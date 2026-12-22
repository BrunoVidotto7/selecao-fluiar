# Logs de eventos de domínio e unidade Verba — design

Data: 2026-12-22

## Intenção

Este design reúne duas melhorias independentes solicitadas em conjunto na mesma entrega:

1. **Logs de eventos de domínio:** acompanhar os eventos centrais do sistema e o que o cliente está fazendo no dia a dia diretamente nos logs da API (Better Stack / `docker logs`). Hoje a API já registra autenticação, convites, categorias, tags, membros da lista, importação e sincronização de loja, mas operações centrais — clientes, listas, ambientes, produtos e ações do cliente na lista — passam sem rastro.
2. **Unidade de medida "Verba":** permitir cadastrar itens orçados por verba (`vb.`) além de `Unidades` (`un.`) e `m²`, tanto na API quanto na interface (formulário de produto, edição inline na lista, visualização do cliente e impressão).

## Objetivos

### Logs de eventos de domínio
1. Emitir logs estruturados em texto (`chave=valor`) via `log.info` para as ações do cliente: abrir lista, abrir link compartilhado, marcar/desmarcar compra e alterar/limpar observação em produto.
2. Emitir logs no mesmo formato para as operações administrativas centrais: CRUD de clientes, listas (incluindo rotação de link compartilhado), ambientes (incluindo reordenação), produtos (incluindo compra/quantidade via `PATCH`) e foto de produto.
3. Manter a correlação automática por `[requestId]` já fornecida pelo `RequestIdFilter`.

### Unidade de medida "Verba"
4. Adicionar `LUMP_SUM` ao enum `ProductUnit` na API e à constraint da tabela `products` via nova migração Flyway `V16`.
5. Aceitar quantidades inteiras de `1` a `999` para `LUMP_SUM` (mesma regra de `UNIT`), mantendo `UNIT` como padrão quando `unit` for omitido.
6. Expor **Verba** no seletor de unidade do formulário de produto (com stepper inteiro `− / +`), aceitar `LUMP_SUM` na Server Action e formatar como `<n> vb.` na tabela da lista, visualização do cliente, resumo de preço (quando quantidade > 1) e impressão.

## Não-objetivos

- Adicionar métricas customizadas no Prometheus/Micrometer (fica apenas em logs).
- Mudar o formato de log para JSON ou alterar a configuração do Vector/Better Stack.
- Travar a quantidade de `Verba` em `1` (usuário escolheu inteiro de `1` a `999`).
- Criar catálogo dinâmico/editável de unidades por escritório.
- Alterar o comportamento de importação/sincronização de loja para detectar `Verba` automaticamente.

## Anti-objetivos

- Vazar qualquer dado pessoal ou sensível nos logs: nunca registrar nome, e-mail, telefone, CPF, texto de observação do cliente, nomes/links de produtos ou valor do `shareToken`.
- Emitir log de sucesso quando a operação falhar por validação, conflito, falta de permissão ou recurso inexistente (404/403/400/409).
- Divergência entre validação do banco, da API e da UI para `LUMP_SUM` (por exemplo, a UI aceitar decimal ou a Server Action rejeitar `LUMP_SUM`).
- Regressão no comportamento existente de `UNIT` e `SQUARE_METER` (stepper, input decimal, edição inline, cálculo de totais, prévia do perfil, tela do cliente e impressão).

## Restrições

- Trabalho em branch limpo (`feat/domain-event-logs`) a partir de `origin/main` via worktree em `.worktrees/domain-event-logs`.
- Toda alteração de schema vai na nova migração `api/src/main/resources/db/migration/V16__add_lump_sum_product_unit.sql` (nunca editar `V11`).
- Mudança aditiva de contrato JSON (aprovada): novo valor `LUMP_SUM` no campo `unit` de produtos.
- Ordem de deploy: publicar API primeiro e UI em seguida. Não fazer rollback apenas da UI após existirem produtos `LUMP_SUM` (a UI anterior rejeitaria salvar esses produtos e exibiria `un.` em vez de `vb.`), nem rollback apenas da API (o enum antigo falharia ao desserializar `LUMP_SUM`).

## Abordagens consideradas

### Parte 1 — Logs de eventos de domínio
1. **`log.info` direto em cada serviço (escolhida):** cada serviço emite uma linha `log.info` no padrão `chave=valor` logo após a operação bem-sucedida, seguindo exatamente `AuthService`, `InvitationService`, `ProductCategoryService` e `ProductTagService`.
   - *Trade-off:* mais simples (KISS), sem abstração extra e consistente com o restante da API; o único limite é o log rodar antes do commit final da transação (rollback inesperado após a linha é raro, pois validações e conflitos ocorrem antes).
2. **Eventos Spring (`ApplicationEventPublisher`) + listener `@TransactionalEventListener(AFTER_COMMIT)`:** cada serviço publica um evento e um listener único escreve o log após o commit.
   - *Trade-off:* garante emissão estritamente pós-commit e centraliza a formatação, mas introduz nova camada, tipos de evento e uma convenção diferente do resto da API (além de exigir cuidado extra com `TransactionTemplate` em `ProductService`).

### Parte 2 — Unidade de medida "Verba"
1. **Inteiro de 1 a 999 igual a `UNIT`, evoluindo `ProductUnit` + `V16` + fonte única na UI (escolhida):** adiciona `LUMP_SUM` ao `ProductUnit` com `min=1`, `max=999`, `maxScale=0` e mensagem `QUANTITY_UNIT_INVALID`, amplia `products_unit_check` na `V16` e centraliza rótulos/validação de unidade em `ui/nextjs/lib/quantity.js`.
   - *Trade-off:* reaproveita integralmente a constraint `products_quantity_unit_check` já existente (`unit = 'SQUARE_METER' or quantity = trunc(quantity)`), o stepper inteiro e a edição inline, permitindo casos como "2 verbas" (ex.: etapas/pavimentos), ao custo de não impedir lançamentos com quantidade > 1.
2. **Quantidade fixa em `1`:** trava o campo de quantidade em `1` no formulário e na tabela, adiciona constraint específica no banco (`unit <> 'LUMP_SUM' or quantity = 1`) e exibe apenas `Verba` sem número.
   - *Trade-off:* impede lançar mais de uma verba por engano, mas introduz regras especiais em `ProductForm`, `RoomTable`, validação e migração.

## Decisões tomadas

### Parte 1 — Catálogo de eventos de log

Todos os eventos usam `log.info` (SLF4J) e carregam apenas UUIDs, papel (`actor`/`role`), enums e sinalizadores booleanos/contagens.

#### Ações do cliente (e abertura de lista)
- `ClientShoppingListService.recordActivity`:
  - `list.opened actor=client officeId={} listId={} clientId={}`
- `ShoppingListService.recordActivity` *(decisão do agente)*:
  - `list.opened actor=admin officeId={} listId={}`
- `ListAccessService.resolve`:
  - `list.share_link result=opened officeId={} listId={} userId={} role={}`
- `ClientShoppingListService.setPurchase`:
  - `product.purchase actor=client officeId={} listId={} productId={} clientId={} bought={} changed={}`
- `ClientShoppingListService.setClientNotes`:
  - `product.client_note actor=client officeId={} listId={} productId={} clientId={} cleared={} changed={}`

#### Ações administrativas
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
  - `create`: `product result=created officeId={} listId={} roomId={} productId={} unit={} bought={}` *(inclusão de `unit`: decisão do agente)*
  - `update`: `product result=updated officeId={} listId={} roomId={} productId={} unit={} bought={}` *(inclusão de `unit`: decisão do agente)*
  - `updateStatus`:
    - quando `request.bought() != null`: `product.purchase actor=admin officeId={} listId={} productId={} bought={} changed={}`
    - quando `request.quantity() != null`: `product result=quantity_updated officeId={} listId={} productId={}`
  - `delete`: `product result=deleted officeId={} listId={} productId={}`
- `ProductImageService` *(decisão do agente)*:
  - `replace`: `product.image result=updated officeId={} listId={} productId={} imageId={}`
  - `delete`: `product.image result=deleted officeId={} listId={} productId={}`

### Parte 2 — Unidade de medida "Verba" (`LUMP_SUM`)

#### Banco de dados (`V16__add_lump_sum_product_unit.sql`)
- Remove a constraint `products_unit_check` e a recria aceitando `('UNIT', 'SQUARE_METER', 'LUMP_SUM')`.
- Mantém `products_quantity_check` (`quantity between 0.01 and 999.99`) e `products_quantity_unit_check` (`unit = 'SQUARE_METER' or quantity = trunc(quantity)`) intactas: juntas elas já restringem `LUMP_SUM` a inteiros entre `1` e `999`.

#### API (`api/`)
- `ProductUnit`: adiciona `LUMP_SUM("1", "999", 0, ErrorMessages.QUANTITY_UNIT_INVALID)` após `SQUARE_METER`.
- `ProductRequest`: continua assumindo `ProductUnit.UNIT` quando `unit == null`.
- `ProductService.create`, `update` e `updateStatus`: já validam com `unit.accepts(quantity)`, aplicando automaticamente a regra inteira `1..999` para `LUMP_SUM` (inclusive em `PATCH /api/products/{id}`).
- `ProductResponse` e `ClientListDetailResponse`: serializam `"LUMP_SUM"` no campo `unit`.
- Cálculo de totais no banco (`ShoppingListRepository`) permanece `quantity * unit_price`, funcionando igualmente para `LUMP_SUM`.

#### Interface (`ui/nextjs/`)
- `lib/quantity.js` *(fonte única de verdade para unidades — decisão do agente)*:
  - `UNIT_OPTIONS`:
    1. `{ value: 'UNIT', label: 'Unidades' }`
    2. `{ value: 'SQUARE_METER', label: 'm²' }`
    3. `{ value: 'LUMP_SUM', label: 'Verba' }`
  - Rótulos curtos (`unitLabel(unit)`): `UNIT -> 'un.'`, `SQUARE_METER -> 'm²'`, `LUMP_SUM -> 'vb.'` (fallback `'un.'`).
  - `formatQuantity(quantity, unit)` usa `unitLabel(unit)` → `1 vb.`, `2 vb.`.
  - Exporta helper `isProductUnit(unit)` (usado pela Server Action `saveProduct`).
- `lib/validation.js`:
  - `validateQuantity(text, unit)` mantém a regra decimal apenas para `SQUARE_METER` e a regra inteira `1..999` (`QUANTITY_UNIT_INVALID`) para `UNIT` e `LUMP_SUM`, com a mesma mensagem da API.
- `components/produtos/ProductForm.js`:
  - Usa o stepper inteiro `− / +` para `UNIT` e `LUMP_SUM`, e o input decimal apenas quando `unidade === 'SQUARE_METER'`.
  - Trocar de `SQUARE_METER` para `LUMP_SUM` revalida uma quantidade decimal e bloqueia o envio com `QUANTITY_UNIT_INVALID` (mesmo comportamento de voltar para `UNIT`).
- `components/lista/RoomTable.js`:
  - Já importa `unitLabel` de `@/lib/quantity`, passando a exibir `vb.` automaticamente ao lado do campo inline de quantidade e validando inteiros `1..999`.
- `components/produtos/actions.js`:
  - Substitui `isUnit` local pelo helper compartilhado (ou inclui `'LUMP_SUM'`), aceitando `LUMP_SUM` em `saveProduct`.
- `components/lista/ClientView.js`, `components/client-shopping/ClientShoppingList.js`, `components/lista/PrintSheet.js` e `lib/format.js` (`priceText`):
  - Já delegam a `formatQuantity(quantity, unit)`, exibindo automaticamente `1 vb.` (e `2 vb. × R$ ...` quando `quantity !== 1` e há preço).
- `components/listas/queries.server.js`: atualiza JSDoc `@typedef` do campo `unit` para `'UNIT' | 'SQUARE_METER' | 'LUMP_SUM'`.
- `README.md`: atualiza a documentação dos valores de `unit` e acrescenta nota de deploy/rollback para `V16` / `LUMP_SUM`.

## O que fica para a implementação

- **API — Logs:** adicionar `Logger` e chamadas `log.info` nos 7 serviços listados, sempre após validação, lock e escrita bem-sucedida; cobrir com testes de integração usando `OutputCaptureExtension` + `CapturedOutput` (formato/campos, ausência de log em erros e ausência de PII/segredos).
- **API — Verba:** criar `V16__add_lump_sum_product_unit.sql`, adicionar `LUMP_SUM` em `ProductUnit` e cobrir criação, edição, `PATCH` de quantidade, rejeição de decimais/limites e leitura de cliente em testes de integração.
- **UI — Verba:** atualizar `lib/quantity.js`, `lib/validation.js`, `ProductForm.js`, `actions.js`, `queries.server.js` e cobrir com testes Vitest (`quantity.test.js`, `ProductForm.test.js`, `RoomTable.test.js`, `actions.test.js`, `ClientShoppingList.test.js`, `PrintSheet.test.js`, `routes.test.js`, `format.test.js`).
