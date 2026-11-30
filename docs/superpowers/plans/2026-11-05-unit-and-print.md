# Unidade (un./m²) e impressão A4 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cada produto tem uma unidade (unidades por padrão, ou m²) com quantidade decimal em m², e arquiteta e cliente podem marcar itens da lista e imprimi-los numa folha A4 organizada.

**Architecture:** A API ganha o campo `unit` no produto e a quantidade passa a `numeric(5,2)`, com a regra de faixa/casas decimais num único lugar (`ProductUnit`) para não duplicar constraints no mesmo campo. A UI ganha um módulo `lib/quantity.js` (formatação e parse pt-BR) usado por formulário, tabelas e impressão. A impressão é 100% UI: estado de seleção no pai (`usePrintSelection`), uma barra de ação e uma folha `PrintSheet` oculta na tela e exibida só em `@media print`.

**Tech Stack:** Java 25 / Spring Boot 4.1 / PostgreSQL 18 / Flyway; Next.js 15 / React 19 / JavaScript / Vitest.

**Spec:** não há documento separado; o acordado em conversa (2026-11-05) está resumido abaixo.

## Spec acordado (resumo)

- **Atualização (2026-11-05):** a árvore foi restaurada ao HEAD, que inclui a feature de categorias. Onde o plano mostra assinaturas sem categoria (`Product(Room, String name, ...)`, `Product.update(...)`, `ProductRequest`, `ProductResponse`), mantenha o parâmetro `ProductCategory category` / `categoryId` / `category` que já existem no código; o plano só acrescenta `unit` e troca o tipo de `quantity`.

- Unidade do produto: `UNIT` (padrão, rótulo "un.") ou `SQUARE_METER` (rótulo "m²"). Produtos existentes viram `UNIT`.
- Em `UNIT`: quantidade inteira de 1 a 999. Em `SQUARE_METER`: de 0,01 a 999,99, até 2 casas decimais. O total continua quantidade × preço; em m² o preço é por m².
- O cliente pode alterar a quantidade (PATCH de status) respeitando a unidade do produto.
- Imprimir: caixinha por item, "selecionar todos" por ambiente, barra "Imprimir selecionados" que só aparece com ≥1 item marcado. Disponível para a arquiteta (lista admin) e para o cliente (`minhas-listas`).
- Folha A4 (layout "A", tabela por ambiente): topo com nome da lista, cliente e data; um bloco por ambiente com colunas Qtd. | Item | Links e observações. Sem preços, sem imagens, sem notas internas (decisão minha: a mesma folha serve aos dois e pode ser entregue ao cliente ou à loja).
- Fora do escopo: lista com mais de um cliente (projeto separado), outras unidades, conversão entre unidades, `ui/html`.

## Global Constraints

- Texto de interface em português do Brasil; código, endpoints e campos JSON em inglês. Rótulos: "un." e "m²".
- API: `./mvnw` (nunca `mvn`); migração nova `V11__add_product_unit.sql`, nunca editar migração aplicada; DTOs são `record`; entidades sem setters públicos; erros via `ApiException`; sem Lombok.
- Um campo não pode ter duas constraints falhando no mesmo valor (só a primeira mensagem por campo é mantida).
- Mensagens de validação duplicadas devem mudar juntas: `api/.../exception/ErrorMessages.java` e `ui/nextjs/lib/validation.js`.
- UI: cores/fontes só por variáveis CSS de `app/styles/app.css` (cor nova precisa de valor em `:root`, no bloco `prefers-color-scheme: dark` e em `:root[data-theme="dark"]`); adições em `lista.css` levam comentário "novo". Testes: Vitest + Testing Library, consultas por role/label em português, sem test ids, `<FeedbackProvider>` para componentes com toast/confirm.
- Não adicionar dependências. Testes primeiro (RED-GREEN-REFACTOR).
- **Não fazer commit** (o `CLAUDE.md` do repositório só permite quando o usuário pedir). A árvore de trabalho já tem muitas alterações não relacionadas (feature de categorias); não use `git add .` nem reverta nada que não seja seu. Onde a skill pede "Commit", o passo aqui é rodar a suíte indicada.
- Mudança de contrato da API (`unit` novo, `quantity` decimal) foi aprovada pelo usuário na conversa.

## Review Focus

1. Quantidade digitada com vírgula ("12,5") vira `12.5` no request; "12.5" (ponto) é inválido em pt-BR e mostra erro, nunca vira 125.
2. Trocar a unidade de m² para unidades com "12,5" no campo mostra erro de validação (sem arredondar em silêncio).
3. PATCH de status com quantidade decimal num produto `UNIT` retorna 422 com `errors.quantity`; num produto `SQUARE_METER` aceita 0,5.
4. Totais: 0,01 × 19,99 não quebra a soma da lista (`estimatedTotal`/`remainingTotal`) nem o resumo por lista (`sum(p.unitPrice * p.quantity)`); a resposta JSON traz `"quantity": 2.00` e a UI exibe "2 un.".
5. A seleção para impressão sobrevive a `router.refresh()` (marcar comprado) e a trocar o filtro; ids de produtos removidos saem da seleção e a folha só imprime itens selecionados que ainda existem.

---

### Task 1: API — persistência e modelo da unidade

**Files:**
- Create: `api/src/main/resources/db/migration/V11__add_product_unit.sql`
- Create: `api/src/main/java/br/com/fluiar/selecao/model/ProductUnit.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Product.java`, `dto/ProductResponse.java`, `dto/ClientListDetailResponse.java` (record `ClientProduct`)
- Test: `api/src/test/java/br/com/fluiar/selecao/model/ProductTest.java`, `model/ProductUnitTest.java` (novo), e os testes que constroem `Product`

**Interfaces:**
- Produces:
  - `enum ProductUnit { UNIT, SQUARE_METER }` com `boolean accepts(BigDecimal quantity)` e `String invalidQuantityMessage()`. `UNIT` aceita inteiros de 1 a 999; `SQUARE_METER` aceita de 0.01 a 999.99 com escala ≤ 2. Mensagens vêm de `ErrorMessages.QUANTITY_UNIT_INVALID` = "Use um número inteiro de 1 a 999." e `ErrorMessages.QUANTITY_AREA_INVALID` = "Use um valor de 0,01 a 999,99, com até 2 casas decimais."
  - `Product(Room room, String name, BigDecimal quantity, ProductUnit unit, BigDecimal unitPrice, String notes, boolean bought, List<ProductLink> links)`, `Product.update(Room, String, BigDecimal quantity, ProductUnit unit, BigDecimal unitPrice, String, boolean, List<ProductLink>)`, `Product.changeQuantity(BigDecimal)`, `BigDecimal getQuantity()`, `ProductUnit getUnit()`. As constantes `MIN_QUANTITY`/`MAX_QUANTITY` saem de `Product`.
  - `ProductResponse.quantity` e `ClientProduct.quantity` viram `BigDecimal`; ambos ganham `ProductUnit unit` logo após `quantity`.

- [ ] **Step 1: Escrever os testes que falham**
  - `ProductUnitTest`: `UNIT` aceita 1 e 999, rejeita 0, 1000, 1.5; `SQUARE_METER` aceita 0.01, 12.5, 999.99, rejeita 0, 0.001, 1000.00.
  - `ProductTest.lineTotalMultipliesUnitPriceByQuantity`: unidade `SQUARE_METER`, quantidade 12.5 × preço 100.00 → `1250.00` (`isEqualByComparingTo`); manter o teste do produto sem preço (total 0).
- [ ] **Step 2: Rodar e ver falhar:** `cd api && ./mvnw test -Dtest='ProductUnitTest,ProductTest'` → falha de compilação (enum/constructor inexistentes).
- [ ] **Step 3: Implementar**
  - `V11__add_product_unit.sql`: `alter table products add column unit varchar(20) not null default 'UNIT'` + check `unit in ('UNIT','SQUARE_METER')`; remover o check antigo de `quantity` (nome padrão do Postgres: `products_quantity_check`), `alter column quantity type numeric(5,2) using quantity`, novo check `quantity between 0.01 and 999.99` e check `unit = 'SQUARE_METER' or quantity = trunc(quantity)`.
  - `Product`: campo `unit` com `@Enumerated(EnumType.STRING)`; `lineTotal()` usa `unitPrice.multiply(quantity)`.
  - Atualizar todos os `new Product(` e `getQuantity()` em `api/src` (`grep -rn "new Product(" api/src`), inclusive `ClientShoppingListServiceTest` (`getQuantity()` passa a `isEqualByComparingTo`).
  - Adicionar as duas constantes de mensagem em `ErrorMessages`.
- [ ] **Step 4: Rodar e ver passar:** os dois testes acima, mais `./mvnw test -Dtest='*RepositoryTest,SummaryQueriesTest'` (a migração roda contra o Testcontainers; o `sum(p.unitPrice * p.quantity)` do `ShoppingListRepository` continua válido). Os testes de controller só voltam a compilar/passar na Task 2.

### Task 2: API — validação e regras de serviço

**Files:**
- Modify: `dto/ProductRequest.java`, `dto/ProductStatusRequest.java`, `service/ProductService.java`
- Test: `controller/ProductControllerTest.java`, `controller/ClientShoppingListControllerTest.java`, demais testes de controller que enviam `quantity`

**Interfaces:**
- Consumes: `ProductUnit.accepts` / `invalidQuantityMessage` (Task 1); `ApiException.invalidField(String field, String message)` existente.
- Produces: contrato da API: request de produto aceita `quantity` numérico (decimal) e `unit` opcional (`null`/ausente = `UNIT`); `PATCH` de status aceita `quantity` decimal opcional. Erros de quantidade vêm em `errors.quantity`.

- [ ] **Step 1: Escrever os testes que falham** (em `ProductControllerTest`, estilo dos testes existentes)
  - `createsSquareMeterProductWithDecimalQuantity`: POST com `quantity: 12.5, unit: "SQUARE_METER"` → 201, `$.unit == "SQUARE_METER"`, `$.quantity` igual a 12.5 (`isEqualTo(12.5)` ou comparação numérica).
  - `createWithoutUnitDefaultsToUnit`: sem `unit` → `$.unit == "UNIT"`.
  - `rejectsDecimalQuantityForUnitProduct`: `quantity: 1.5, unit: "UNIT"` → 422, `errors.quantity == ErrorMessages.QUANTITY_UNIT_INVALID`.
  - `rejectsQuantityOutOfRangeForSquareMeter`: `0` e `1000` e `1.234` → 422 com `QUANTITY_AREA_INVALID`.
  - `statusPatchAppliesProductUnit` (Review Focus 3): PATCH `quantity: 0.5` em `UNIT` → 422; em `SQUARE_METER` → 200.
  - Atualizar o teste de quantidade ausente (continua `REQUIRED`) e o de quantidade 0 (antes `QUANTITY_TOO_LOW`, agora `QUANTITY_UNIT_INVALID`); outro escritório → 404 continua coberto pelos testes existentes (nenhum endpoint novo).
- [ ] **Step 2: Rodar e ver falhar:** `./mvnw test -Dtest=ProductControllerTest`.
- [ ] **Step 3: Implementar**
  - `ProductRequest`: `@NotNull BigDecimal quantity` (única constraint do campo; sem `@Min/@Max/@Digits`), `ProductUnit unit` com `null → UNIT` no construtor compacto. `ProductStatusRequest.quantity` vira `BigDecimal` sem constraints.
  - `ProductService.create/update`: primeira instrução valida `request.unit().accepts(request.quantity())`, senão `ApiException.invalidField("quantity", unit.invalidQuantityMessage())`. `updateStatus`: valida contra `product.getUnit()` depois de carregar o produto.
  - Ajustar `ProductStoreSyncControllerTest`, `PublicListControllerTest`, `RoomControllerTest`, `ShoppingListControllerTest` e `ClientShoppingListControllerTest` onde comparam `quantity` (JSON passa a ter escala 2).
- [ ] **Step 4: Rodar e ver passar:** `./mvnw verify` (Docker ativo). Esperado: tudo verde.

### Task 3: UI — módulo de quantidade e mensagens

**Files:**
- Create: `ui/nextjs/lib/quantity.js`, `ui/nextjs/lib/quantity.test.js`
- Modify: `ui/nextjs/lib/validation.js`, `ui/nextjs/test-support/fixtures.js` (`PRODUCT` e itens do cliente ganham `unit: 'UNIT'`), `ui/nextjs/components/listas/queries.server.js` (typedefs: `quantity: number, unit: 'UNIT' | 'SQUARE_METER'`)

**Interfaces:**
- Produces (em `lib/quantity.js`):
  - `UNIT_OPTIONS`: `[{ value: 'UNIT', label: 'Unidades' }, { value: 'SQUARE_METER', label: 'm²' }]`
  - `formatQuantity(quantity: number, unit: string): string` → `"3 un."`, `"12,5 m²"`, `"8,75 m²"` (pt-BR, sem zeros à direita).
  - `parseQuantity(text: string): number` → aceita só vírgula decimal e dígitos ("12,5" → 12.5); texto inválido (inclui "12.5") → `NaN`.
  - `quantityRule(unit)`: regra para `validateField` (`UNIT`: inteiro 1–999; `SQUARE_METER`: 0,01–999,99 com até 2 casas).
- Em `validation.js`: exportar `QUANTITY_UNIT_INVALID = 'Use um número inteiro de 1 a 999.'` e `QUANTITY_AREA_INVALID = 'Use um valor de 0,01 a 999,99, com até 2 casas decimais.'` (idênticas às do Java) e um validador `validateQuantity(text, unit): string` que as usa e devolve `''` quando válido.

- [ ] **Step 1: Escrever os testes que falham** (`quantity.test.js`): `formatQuantity(3,'UNIT') === '3 un.'`; `formatQuantity(12.5,'SQUARE_METER') === '12,5 m²'`; `parseQuantity('12,5') === 12.5`; `Number.isNaN(parseQuantity('12.5'))`; `validateQuantity('1,5','UNIT') === QUANTITY_UNIT_INVALID`; `validateQuantity('0','SQUARE_METER') === QUANTITY_AREA_INVALID`; `validateQuantity('12,5','SQUARE_METER') === ''`.
- [ ] **Step 2: Rodar e ver falhar:** `cd ui/nextjs && npx vitest run lib/quantity.test.js`.
- [ ] **Step 3: Implementar** os quatro exports e o validador; sem dependências novas (usar `Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 })`).
- [ ] **Step 4: Rodar e ver passar:** `npx vitest run lib/quantity.test.js lib/validation.test.js`.

### Task 4: UI — formulário do produto e server actions

**Files:**
- Modify: `ui/nextjs/components/produtos/ProductForm.js`, `produtos/product-values.js`, `produtos/actions.js`
- Test: `produtos/ProductForm.test.js`, `produtos/product-values.test.js`, `produtos/actions.test.js`

**Interfaces:**
- Consumes: `UNIT_OPTIONS`, `parseQuantity`, `validateQuantity` (Task 3).
- Produces: `toProductRequest(values)` devolve `quantity: number` (via `parseQuantity(values.qtd)`) e `unit: values.unidade`; `productFieldMap` mapeia `unit: 'unidade'`; as actions de criar/atualizar/`patchProduct` aceitam `quantity` decimal finito (hoje exigem `Number.isInteger`) e repassam `unit` quando enviado.

- [ ] **Step 1: Escrever os testes que falham**
  - `product-values.test.js`: `qtd: '12,5', unidade: 'SQUARE_METER'` → `{ quantity: 12.5, unit: 'SQUARE_METER' }`.
  - `ProductForm.test.js`: o seletor "Unidade" começa em "Unidades"; escolher "m²" permite digitar "12,5" e salvar enviando `quantity: 12.5, unit: 'SQUARE_METER'`; com "m²" e "12,5" voltar para "Unidades" e salvar mostra `QUANTITY_UNIT_INVALID` sob o campo e não envia (Review Focus 2); "12.5" em m² mostra `QUANTITY_AREA_INVALID` (Review Focus 1); produto existente em m² abre com unidade "m²" e quantidade "12,5".
  - `actions.test.js`: quantidade 12.5 é aceita; `NaN` continua rejeitada.
- [ ] **Step 2: Rodar e ver falhar:** `npx vitest run components/produtos`.
- [ ] **Step 3: Implementar**
  - Select de unidade (padrão `Fields.js`) ao lado de "Quantidade", chave de formulário `unidade` (padrão `UNIT`; em edição, `product.unit`). O estado `qtd` é string pt-BR. O stepper −/+ só aparece em `UNIT`; em m² o campo é `inputMode="decimal"` sem stepper (decisão minha). Validação via `validateQuantity(values.qtd, values.unidade)`, revalidando ao trocar a unidade.
  - Ajustar `actions.js` (linhas de validação de `quantity`) sem afrouxar o resto.
- [ ] **Step 4: Rodar e ver passar:** `npx vitest run components/produtos lib`.

### Task 5: UI — exibição da quantidade com unidade

**Files:**
- Modify: `ui/nextjs/components/lista/RoomTable.js`, `lista/ClientView.js`, `client-shopping/ClientShoppingList.js`, `app/styles/lista.css` (rótulo da unidade, comentário "novo")
- Test: `lista/RoomTable.test.js`, `client-shopping/ClientShoppingList.test.js`, `lista/ShoppingList.test.js`

**Interfaces:**
- Consumes: `formatQuantity`, `quantityRule`, `parseQuantity` (Task 3).
- Produces: `RoomTable` mostra o editor inline de quantidade com o rótulo da unidade ao lado ("un." ou "m²") e passa `quantity: number` ao `onQty`; `ClientView` e `ClientShoppingList` mostram `formatQuantity(item.quantity, item.unit)`; o texto de preço `priceText` do `RoomTable` usa `formatQuantity` quando a quantidade ≠ 1 (ex.: "12,5 m² × R$ 100,00").

- [ ] **Step 1: Escrever os testes que falham**
  - `RoomTable.test.js`: item em m² com 12,5 mostra o campo "Quantidade" com "12,5" e o rótulo "m²"; editar para "13,5" e sair do campo chama `onQty(id, 13.5)`; item `UNIT` com "1,5" mostra `QUANTITY_UNIT_INVALID` e não chama `onQty`.
  - `ClientShoppingList.test.js`: mostra "2 un." e "12,5 m²".
  - `ShoppingList.test.js` (visão do cliente, `ClientView`): mostra a quantidade formatada.
- [ ] **Step 2: Rodar e ver falhar:** `npx vitest run components/lista components/client-shopping`.
- [ ] **Step 3: Implementar.** No `RoomTable`, trocar `QUANTITY_RULE`/`MIN_QUANTITY`/`MAX_QUANTITY` fixos por `validateQuantity(draft, item.unit)`; `type="number"` com `step` `1` ou `0.01` por unidade deixa de servir para vírgula, então usar `type="text" inputMode="decimal"` e `parseQuantity`.
- [ ] **Step 4: Rodar e ver passar:** `npx vitest run components/lista components/client-shopping components/produtos`.

### Task 6: UI — seleção e folha de impressão

**Files:**
- Create: `ui/nextjs/components/lista/usePrintSelection.js`, `lista/PrintBar.js`, `lista/PrintSheet.js` e um `*.test.js` para cada
- Modify: `ui/nextjs/app/styles/app.css` (variáveis `--print-bg` e `--print-fg`, mesmos valores claros nos três blocos), `app/styles/lista.css` (regras de impressão, comentário "novo")

**Interfaces:**
- Produces:
  - `usePrintSelection(rooms): { selected: Set<string>, toggle(id: string): void, toggleRoom(room): void, isRoomSelected(room): boolean, clear(): void }`. Ao receber `rooms` novos, descarta ids que não existem mais (Review Focus 5).
  - `<PrintBar count={number} onPrint={() => void} onClear={() => void} />`: renderiza `null` com `count === 0`; senão "N itens selecionados" (singular "1 item selecionado"), botões "Limpar" e "Imprimir selecionados".
  - `<PrintSheet title={string} clientName={string | undefined} rooms={Room[]} selected={Set<string>} />`: tabela por ambiente só com os itens selecionados, na ordem da lista, ambientes sem selecionados omitidos; colunas "Qtd." (`formatQuantity`), "Item", "Links e observações" (host + observação de cada link, e "Observação do cliente: …" quando houver `clientNotes`); topo com título, "Cliente: …" (se informado) e a data de hoje em pt-BR (`America/Sao_Paulo`). Nenhum preço, imagem ou nota interna. Raiz com classe `print-sheet`.

- [ ] **Step 1: Escrever os testes que falham**
  - Hook: `toggle` marca/desmarca; `toggleRoom` marca todos do ambiente e, com todos marcados, desmarca; trocar `rooms` removendo um produto remove o id; `clear` esvazia.
  - `PrintBar`: nada com 0; "1 item selecionado" e "2 itens selecionados"; "Imprimir selecionados" chama `onPrint`.
  - `PrintSheet`: com 2 de 4 itens selecionados mostra só esses dois e o nome do ambiente que os contém, e não mostra o ambiente sem selecionados; mostra "12,5 m²"; não mostra o preço nem a nota interna do produto (`notes`); com `clientName` mostra "Cliente: Maria Souza".
- [ ] **Step 2: Rodar e ver falhar:** `npx vitest run components/lista/usePrintSelection.test.js components/lista/PrintBar.test.js components/lista/PrintSheet.test.js`.
- [ ] **Step 3: Implementar** os três módulos. CSS: `.print-sheet { display: none }` na tela; em `@media print`, `@page { size: A4; margin: 15mm }`, esconder todo o resto com `body * { visibility: hidden }` e `.print-sheet, .print-sheet * { visibility: visible }`, `.print-sheet { display: block; position: absolute; inset: 0 auto auto 0; width: 100%; background: var(--print-bg); color: var(--print-fg) }`, `tr { break-inside: avoid }` e `thead { display: table-header-group }`. A folha usa sempre fundo branco/texto escuro, mesmo com o tema escuro.
- [ ] **Step 4: Rodar e ver passar:** os três testes acima.

### Task 7: UI — ligar a impressão nas listas da arquiteta e do cliente

**Files:**
- Modify: `ui/nextjs/components/lista/ShoppingList.js`, `lista/RoomTable.js` (coluna de seleção), `client-shopping/ClientShoppingList.js`
- Test: `lista/ShoppingList.test.js`, `lista/RoomTable.test.js`, `client-shopping/ClientShoppingList.test.js`

**Interfaces:**
- Consumes: `usePrintSelection`, `PrintBar`, `PrintSheet` (Task 6). `RoomTable` ganha props `selected: Set<string>`, `onSelect(id)`, `onSelectRoom(room)`, `roomSelected: boolean`.
- Produces: caixinha por item com `aria-label` "Imprimir: {nome do item}"; caixinha por ambiente com `aria-label` "Selecionar todos de {ambiente}"; `PrintBar` e `PrintSheet` montados em cada lista; `onPrint` chama `window.print()`.

- [ ] **Step 1: Escrever os testes que falham** (em cada lista, com `window.print = vi.fn()`)
  - Marcar um item mostra "1 item selecionado"; "Imprimir selecionados" chama `window.print` uma vez e a `PrintSheet` contém só o item marcado.
  - Marcar "Selecionar todos de {ambiente}" marca todos os itens daquele ambiente.
  - Review Focus 5: marcar item, trocar o filtro (Pendentes/Comprados) e fazer rerender com `list` novo (simula `router.refresh()`) mantém a seleção; rerender sem o produto remove-o da contagem.
  - Lista da arquiteta: a folha mostra `clientName` da lista; lista do cliente: não precisa de "Cliente:" (passar `undefined`) — a assinatura do escritório já está na tela.
  - Marcar para impressão não altera "Comprado" nem chama `onToggle`.
- [ ] **Step 2: Rodar e ver falhar:** `npx vitest run components/lista components/client-shopping`.
- [ ] **Step 3: Implementar.** Em `ShoppingList` a seleção só existe no modo "edit" (a prévia do cliente `ClientView` fica sem seleção). A seleção independe do filtro: a folha imprime todos os selecionados, mesmo os escondidos pelo filtro (decisão minha). `PrintBar` fica no fim da página, fixa na parte inferior, estilo com variáveis existentes.
- [ ] **Step 4: Rodar e ver passar:** `npx vitest run components/lista components/client-shopping`.

### Task 8: Verificação final

- [ ] **Step 1:** `cd api && ./mvnw verify` → tudo verde.
- [ ] **Step 2:** `cd ui/nextjs && npm test && npm run lint` → testes verdes; só os dois avisos `no-img-element` conhecidos.
- [ ] **Step 3:** `npm run build` (pare o dev server antes) → compila.
- [ ] **Step 4:** Atualizar o exemplo de `README.md` (linha ~241) para incluir `"unit":"UNIT"` e uma linha explicando `SQUARE_METER`; conferir o prévia de impressão no navegador (Ctrl/Cmd+P) em A4 com 2 ambientes, tema claro e escuro, e relatar o que viu.
- [ ] **Step 5:** `git status` e informar ao usuário os arquivos alterados por este plano, sem commitar.

---

## Self-review

- **Cobertura do spec:** unidade e padrão (T1, T2, T4), decimais só em m² (T1, T2, T3), PATCH do cliente respeita a unidade (T2), exibição em lista/cliente/prévia (T5), seleção e botão (T6, T7), folha A4 layout "A" sem preços (T6), arquiteta e cliente (T7). O Review Focus tem teste em T2 (3, 4), T3/T4 (1, 2) e T7 (5).
- **Consistência de tipos:** `unit` é `'UNIT' | 'SQUARE_METER'` na API e na UI; `quantity` é `BigDecimal`/`number`; `formatQuantity(quantity, unit)` e `parseQuantity` têm a mesma assinatura em T3–T6.
- **Proporção:** o plano descreve decisões e testes; os corpos ficam com o implementador.
