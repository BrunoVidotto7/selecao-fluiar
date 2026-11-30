# Categorias de produto — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Todo produto passa a ter uma categoria obrigatória do escritório, filtrável nas telas de itens do admin e do cliente, com gestão de categorias em `/escritorio`; junto, `/my-lists` vira `/minhas-listas`.

**Architecture:** Nova entidade `ProductCategory` por escritório, com apagar lógico (`deleted_at`). As 19 categorias iniciais nascem por um trigger em `offices`, que também atende escritórios novos e os testes. `Product` ganha `category` (FK, not null). A API expõe CRUD em `/api/office/categories` e inclui `category` nas respostas de produto. A UI ganha `CategoryManager` em `/escritorio`, um select no `ProductForm` e um filtro compartilhado (`lib/category-filter.js`) nas duas telas de itens.

**Tech Stack:** Java 25 / Spring Boot 4.1 / PostgreSQL 18 / Flyway / Testcontainers; Next.js 15 / React 19 / Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-05-product-categories-design.md` (leia junto; este plano argumenta a partir dele).

## Global Constraints

- Textos para o usuário em português do Brasil; código, endpoints e campos JSON em inglês.
- Categorias iniciais, nomes exatos (19): Marcenaria, Mobiliário solto, Pedras, Louças e metais, Vidros e espelhos, Esquadrias, Pisos, revestimentos e rodapés, Eletrodomésticos, Equipamentos, Luminotécnica, Elétrica, Hidráulica, Adornos, Acessibilidade, Têxteis, Forros, Acústica, Tintas e texturas, Outros.
- Ordem alfabética pt-BR, sem diferenciar maiúsculas nem acentos; "Outros" entra na ordem normal.
- Nome da categoria: obrigatório, até 60 caracteres, único por escritório pelo `name_key` (trim, espaços colapsados, minúsculas, sem acentos).
- Mensagens exatas: `CATEGORY_REQUIRED` "Escolha uma categoria."; nome vazio "Informe o nome da categoria."; nome longo "Use até 60 caracteres."; duplicado "Já existe uma categoria com esse nome."; produto com categoria inválida "Escolha uma categoria do escritório.". Duplicar em `ErrorMessages.java` e `ui/nextjs/lib/validation.js`.
- Outro escritório → 404 nos endpoints com ID; `categoryId` inválido no corpo do produto → 400 no campo `categoryId` (precedente: `roomOfList`).
- Sem dependências novas. Nunca editar migrações já aplicadas; a nova é `V10__add_product_categories.sql`.
- Processo (`AGENTS.md`): TDD, KISS, sem mudanças não relacionadas. **Commits só com autorização do usuário**: pergunte antes do primeiro commit. As mensagens são uma frase curta no imperativo terminada em ponto, com o trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Rode `git status` antes de `git add`.
- Comandos: API em `api/` com `./mvnw`; UI em `ui/nextjs/` com `npm`. Antes de terminar: `./mvnw verify`, `npm test && npm run lint`, e `npm run build` (há rotas novas).

## Review Focus

1. **Renomear a categoria para o próprio nome com outra grafia** ("pedras" → "Pedras"): deve salvar, sem dar duplicado consigo mesma. O teste fica na Task 4.
2. **Duas criações simultâneas com o mesmo nome**: a segunda recebe 409 pelo `DataIntegrityViolation` (unique em `name_key`), nunca 500 nem duas linhas. O teste fica na Task 4.
3. **Escritório criado depois da migração** (`provision-admin.sql`/testes): já nasce com as 19. O trigger cobre isso e o teste fica na Task 2.
4. **Produto em categoria apagada, editado sem trocar a categoria**: salva normalmente, e a edição de nome/preço não é bloqueada. O teste fica na Task 3.
5. **A categoria filtrada some depois de um refresh**, porque o admin apagou a categoria ou o último produto dela: o filtro volta para "Todas as categorias", sem tela vazia presa. O teste fica na Task 7.

---

### Task 1: Rota `/minhas-listas` e regra de idioma nos docs

**Files:**
- Move: `ui/nextjs/app/(app)/my-lists/` → `ui/nextjs/app/(app)/minhas-listas/` (`layout.js`, `page.js`, `page.test.js`, `[id]/page.js`)
- Modify (string `/my-lists` → `/minhas-listas`): `components/layout/AppShell.js`, `lib/auth-routing.js`, `lib/revalidate.server.js`, `components/client-shopping/ClientLists.js`, `components/client-shopping/ClientShoppingList.js`, `components/invitation/InvitationForm.js`, `app/l/[shareToken]/page.js`, mais todos os testes que o `grep -rl "my-lists" ui/nextjs --exclude-dir=node_modules --exclude-dir=.next` encontrar
- Modify docs: `README.md:27`, `ui/AGENTS.md:15,46,98`, `AGENTS.md:12-13`, `api/AGENTS.md:87`, `CLAUDE.md:13`, `.github/copilot-instructions.md:13`

**Interfaces:**
- Produces: a rota do cliente é `/minhas-listas` e `/minhas-listas/[id]`; as Tasks 7 e seguintes usam esse caminho.

- [ ] **Step 1:** Atualize primeiro as expectativas dos testes (`app/routes.test.js`, `lib/auth-routing.test.js`, `ClientLists.test.js`, `AppShell.test.js`, `InvitationForm.test.js`, `app/l/[shareToken]/page.test.js` etc.) de `/my-lists` para `/minhas-listas`.
- [ ] **Step 2:** Rode `npx vitest run` em `ui/nextjs/`. Esperado: FAIL nos testes alterados.
- [ ] **Step 3:** Use `git mv` para mover a pasta e troque as strings no código.
- [ ] **Step 4:** Rode `npm test && npm run lint`. Esperado: PASS. Confirme também que `grep -rn "my-lists" ui/nextjs --exclude-dir=node_modules --exclude-dir=.next` não retorna nada.
- [ ] **Step 5:** Reescreva a regra de idioma nos docs com este texto: "User-facing text and UI routes are Brazilian Portuguese. Only code is English: identifiers, props, test names, comments, API endpoints and JSON fields." Remova "legacy UI route names are kept" e "New route folders … are English; preserve legacy route names". Troque `/my-lists` por `/minhas-listas` no README e no `ui/AGENTS.md`.
- [ ] **Step 6:** Commit (com autorização) com a mensagem `Rename the client lists route to /minhas-listas.`

### Task 2: Tabela, seed e entidade de categorias

**Files:**
- Create: `api/src/main/resources/db/migration/V10__add_product_categories.sql`
- Create: `api/src/main/java/br/com/fluiar/selecao/model/ProductCategory.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/repository/ProductCategoryRepository.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Product.java` (campo `category`)
- Test: `api/src/test/java/br/com/fluiar/selecao/repository/ProductCategoryMigrationTest.java`, `api/src/test/java/br/com/fluiar/selecao/model/ProductCategoryTest.java`

**Interfaces:**
- Produces:
  - `ProductCategory(UUID officeId, String name)`; `UUID getId()`, `UUID getOfficeId()`, `String getName()`, `boolean isDeleted()`, `void rename(String name)`, `void delete(Instant at)`, `void restore(String name)`. Constantes `NAME_MAX_LENGTH = 60`, `DEFAULT_NAME = "Outros"`. Estático `static String keyOf(String name)`.
  - `Product`: `@ManyToOne(fetch = LAZY, optional = false) ProductCategory category`; `getCategory()`; construtor e `update(...)` ganham `ProductCategory category` como **segundo** parâmetro (logo após `room`).
  - `ProductCategoryRepository extends JpaRepository<ProductCategory, UUID>`:
    - `Optional<ProductCategory> findByIdAndOfficeId(UUID id, UUID officeId)`
    - `Optional<ProductCategory> findByIdAndOfficeIdAndDeletedAtIsNull(UUID id, UUID officeId)`
    - `@Lock(PESSIMISTIC_WRITE)` `findActiveForUpdate(UUID id, UUID officeId)`
    - `Optional<ProductCategory> findByOfficeIdAndNameKey(UUID officeId, String nameKey)`
    - `List<ProductCategoryResponse> findActiveSummaries(UUID officeId)`: JPQL com `left join Product p on p.category = c`, `count(p.id)`, `where c.officeId = :officeId and c.deletedAt is null`, sem `order by` (a ordem é aplicada no service). O record `ProductCategoryResponse(UUID id, String name, long productCount)` é criado aqui, em `dto/`.

- [ ] **Step 1: Testes que falham**
  - `ProductCategoryTest.keyOfNormalizesCaseAccentsAndSpaces`: `keyOf("  Louças   e METAIS ")` == `"loucas e metais"`; `keyOf("Têxteis")` == `"texteis"`.
  - `ProductCategoryMigrationTest extends ApiIntegrationTest`:
    - `newOfficeGetsTheNineteenDefaultCategories`: `createAdmin(...)` e depois `select name from product_categories where office_id = ?` contém exatamente os 19 nomes das Global Constraints, todos com `deleted_at is null`.
    - `seededKeysMatchJavaNormalization`: para cada linha, `name_key` == `ProductCategory.keyOf(name)`.
    - `existingProductsMoveToOutros`: em um schema isolado `migration_check` do container, rode `Flyway.configure().dataSource(...).schemas("migration_check").target("9").migrate()`, insira office/client/list/room/product com SQL, faça `migrate()` até a 10 e confira que `products.category_id` aponta para "Outros" do mesmo escritório e que a coluna é `NOT NULL`. Depois, drop do schema.
- [ ] **Step 2:** Rode `./mvnw test -Dtest='ProductCategory*'`. Esperado: FAIL (classe ou tabela inexistente).
- [ ] **Step 3: Migração V10.** Nesta ordem:
  1. Tabela `product_categories (id uuid pk, office_id uuid not null references offices on delete cascade, name varchar(60) not null, name_key varchar(60) not null, deleted_at timestamptz, created_at timestamptz not null, updated_at timestamptz not null)`, com `unique (office_id, name_key)`.
  2. Função `seed_product_categories(p_office uuid)`, que insere os 19 pares `(name, name_key)` escritos literalmente (as chaves precisam bater com `keyOf`), com `gen_random_uuid()` e `now()`.
  3. Chamada da função para cada escritório existente.
  4. Trigger `AFTER INSERT ON offices FOR EACH ROW` chamando a função. Ele substitui a ideia do spec de mexer em `provision-admin.sql`: assim a lista fica num lugar só, e o script de provisionamento e os testes herdam o seed. Comente isso no SQL.
  5. `products.category_id uuid references product_categories`; `update` via `rooms → shopping_lists → clients` para a "Outros" do escritório; `set not null`; índice `products(category_id)`.
- [ ] **Step 4:** Crie a entidade e o repositório. `keyOf` usa `Normalizer.normalize(NFD)`, remove `\p{M}`, aplica `toLowerCase(Locale.ROOT)`, colapsa `\s+` e faz `strip()`. O construtor, `rename` e `restore` recalculam `nameKey`. `restore` zera `deletedAt`.
- [ ] **Step 5:** Ajuste os dois `new Product(...)`/`update(...)` existentes em `ProductService` só para compilar, passando `null` temporariamente (a Task 3 resolve). Rode `./mvnw test -Dtest='ProductCategory*'`. Esperado: PASS. O resto da suíte que cria produtos fica vermelho até a Task 3 (coluna `NOT NULL`); é esperado, e as Tasks 2 e 3 devem ser executadas em sequência.
- [ ] **Step 6:** Commit (com autorização) com a mensagem `Add product categories with default seed per office.`

### Task 3: Categoria obrigatória no produto e nas respostas

**Files:**
- Modify: `exception/ErrorMessages.java` (`CATEGORY_REQUIRED`, `CATEGORY_NOT_IN_OFFICE`), `dto/ProductRequest.java`, `dto/ProductResponse.java`, `dto/RoomResponse.java` (se ele monta o produto; senão, onde o produto de `ListDetailResponse` é montado), `dto/ClientListDetailResponse.java`, `service/ProductService.java`
- Create: `dto/ProductCategoryRef.java`
- Modify tests: `support/ApiIntegrationTest.java` (`createProduct` e o novo helper), os bodies de produto em `ProductControllerTest`, `ProductStoreSyncControllerTest` e `PublicListControllerTest` (16 ocorrências de `"roomId"`)
- Test: `ProductControllerTest`, `ClientShoppingListControllerTest` (ou o teste que cobre `GET /api/client/lists/{id}`)

**Interfaces:**
- Consumes: Task 2 (seed e entidade).
- Produces:
  - `ProductRequest` ganha `@NotNull(message = ErrorMessages.CATEGORY_REQUIRED) UUID categoryId`.
  - `record ProductCategoryRef(UUID id, String name, boolean deleted)` com `static of(ProductCategory)`.
  - JSON: `ProductResponse.category`, o produto em `ListDetailResponse.rooms[].products[].category` e `ClientListDetailResponse.rooms[].products[].category`, todos `{ id, name, deleted }`.
  - Helper de teste: `protected UUID categoryId(TestSession session, String name)` (via `jdbc`). `createProduct` passa a enviar `categoryId(session, "Outros")`.

- [ ] **Step 1: Testes que falham** em `ProductControllerTest`:
  - `createRequiresCategory`: sem `categoryId` → 400 `errors.categoryId` = "Escolha uma categoria.".
  - `createRejectsCategoryOfAnotherOffice`: → 400 `errors.categoryId` = "Escolha uma categoria do escritório.".
  - `createRejectsDeletedCategory` (apague com `jdbc.update("update product_categories set deleted_at = now() where id = ?")`): o mesmo 400.
  - `responseIncludesCategory`: `$.category.name` = "Pedras" e `$.category.deleted` = false.
  - `updateKeepingDeletedCategorySucceeds` (Review Focus 4): o produto em "Pedras" tem a categoria apagada via `jdbc` e por PUT com outro nome e o mesmo `categoryId` → 200 com `category.deleted` = true.
  - `updateMovingToDeletedCategoryFails`: → 400 `errors.categoryId`.
  - `listDetailIncludesCategory`: `GET /api/lists/{id}` traz `$.rooms[0].products[0].category.name`.
  - No teste do cliente: `clientListIncludesCategory` com `category.name` e `category.deleted`.
- [ ] **Step 2:** Rode `./mvnw test -Dtest='ProductControllerTest,ClientShoppingList*'`. Esperado: FAIL.
- [ ] **Step 3:** Em `ProductService`, crie `private ProductCategory categoryFor(UUID officeId, UUID categoryId, Product current)`. Ele retorna a categoria de `current` quando `current != null` e o id é o mesmo. Senão, retorna `findByIdAndOfficeIdAndDeletedAtIsNull` ou lança `ApiException.invalidField("categoryId", CATEGORY_NOT_IN_OFFICE)`. Use em `create`/`update` no lugar do `null` da Task 2. Atualize os DTOs.
- [ ] **Step 4:** Atualize o helper e os bodies de teste existentes. Rode `./mvnw verify`. Esperado: BUILD SUCCESS (o ruído esperado está no `CLAUDE.md`).
- [ ] **Step 5:** Commit (com autorização) com a mensagem `Require a category on every product.`

### Task 4: CRUD de categorias na API

**Files:**
- Create: `controller/ProductCategoryController.java`, `service/ProductCategoryService.java`, `dto/ProductCategoryRequest.java`
- Modify: `exception/ErrorMessages.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ProductCategoryControllerTest.java`

**Interfaces:**
- Consumes: Task 2 (`ProductCategory`, `ProductCategoryRepository`, `ProductCategoryResponse`), Task 3 (`categoryId` no produto, `createProduct` com categoria, `CATEGORY_REQUIRED`/`CATEGORY_NOT_IN_OFFICE` já em `ErrorMessages`).
- Produces (todos ADMIN, por cair em `/api/**` no `SecurityConfig`):
  - `GET /api/office/categories` → 200 `[{ id, name, productCount }]`, só ativas, em ordem pt-BR (`Collator.getInstance(Locale.forLanguageTag("pt-BR"))` com `setStrength(Collator.PRIMARY)`).
  - `POST /api/office/categories` `{ name }` → 201 `{ id, name, productCount }`.
  - `PUT /api/office/categories/{id}` `{ name }` → 200 `{ id, name, productCount }`.
  - `DELETE /api/office/categories/{id}` → 204.
  - `ProductCategoryRequest(@NotBlank(message = CATEGORY_NAME_REQUIRED) @Size(max = 60, message = CATEGORY_NAME_TOO_LONG) String name)`, normalizado com `Inputs.text`.
  - `ErrorMessages`: `CATEGORY_NAME_REQUIRED`, `CATEGORY_NAME_TOO_LONG`, `CATEGORY_NAME_IN_USE` (textos nas Global Constraints).

- [ ] **Step 1: Testes que falham** em `ProductCategoryControllerTest`:
  - `listsActiveCategoriesInPortugueseAlphabeticalOrder`: os nomes do GET vêm na ordem pt-BR. "Acessibilidade" é o primeiro, "Vidros e espelhos" o último e "Outros" fica entre "Mobiliário solto" e "Pedras".
  - `createsCategoryAndListsIt`: POST "Paisagismo" responde 201 com `productCount` 0, e a categoria aparece no GET.
  - `rejectsBlankAndTooLongNames`: `""` → 400 `errors.name` = "Informe o nome da categoria."; 61 caracteres → "Use até 60 caracteres.".
  - `rejectsDuplicateOfActiveIgnoringCaseAndAccents`: POST "pedras" e POST "PEDRAS " → 409 `errors.name` = "Já existe uma categoria com esse nome.".
  - `recreatingDeletedCategoryRestoresIt`: DELETE "Pedras" e depois POST "pedras" → 201 com o **mesmo id** e o nome "pedras". O produto antigo volta a contar.
  - `renamesCategoryKeepingProducts`: um produto criado nela passa a mostrar o `category.name` novo no `GET /api/products/{id}`.
  - `renameToOwnNameWithDifferentCaseSucceeds` (Review Focus 1).
  - `renameToDeletedCategoryNameIsDuplicate`: 409 `errors.name`.
  - `deleteHidesCategoryFromList`: DELETE → 204, e a categoria some do GET. DELETE de novo → 404.
  - `productCountCountsProductsInCategory`: criar 2 produtos em "Pedras" dá `productCount` 2.
  - `concurrentCreatesWithSameNameYieldOneRow` (Review Focus 2): use `requestsDuringConcurrentTransaction` do base para chegar a `[201, 409]` e a uma única linha.
  - `anotherOfficeCategoryIs404`: PUT e DELETE com id de outro escritório → 404.
  - `clientAccountIsForbidden`: a conta CLIENT recebe 403 no GET.
- [ ] **Step 2:** Rode `./mvnw test -Dtest=ProductCategoryControllerTest`. Esperado: FAIL (404 em todos).
- [ ] **Step 3:** Implemente o service com `ProductCategoryResponse list(UUID officeId)`, `create(UUID officeId, ProductCategoryRequest)`, `rename(UUID officeId, UUID id, ProductCategoryRequest)` e `delete(UUID officeId, UUID id)`. O `create` busca por `findByOfficeIdAndNameKey`: se achar uma ativa, lança `ApiException.conflict("name", CATEGORY_NAME_IN_USE)`; se achar uma apagada, chama `restore(name)`; se não achar, cria com `saveAndFlush`. O `rename` usa `findActiveForUpdate` (404 se não achar) e lança conflict se a chave pertencer a **outro** id. O `delete` usa `findActiveForUpdate` e `delete(Instant.now(clock))`. A resposta de create/rename calcula `productCount` com `productRepository.countByCategoryId(id)`, um método derivado novo em `ProductRepository`. O controller segue o `ClientController`, com uma chamada de service por endpoint.
- [ ] **Step 4:** Rode `./mvnw test -Dtest=ProductCategoryControllerTest`. Esperado: PASS. Depois rode `./mvnw verify`. Esperado: BUILD SUCCESS.
- [ ] **Step 5:** Commit (com autorização) com a mensagem `Manage office product categories through the API.`

### Task 5: Gestão de categorias em `/escritorio`

**Files:**
- Create: `ui/nextjs/components/escritorio/CategoryManager.js`, `ui/nextjs/components/escritorio/CategoryManager.test.js`
- Modify: `ui/nextjs/components/escritorio/actions.js` (+ `actions.test.js`), `ui/nextjs/app/(app)/(admin)/escritorio/page.js`, `ui/nextjs/lib/validation.js`

**Interfaces:**
- Consumes: os endpoints da Task 4.
- Produces:
  - Em `lib/validation.js`: `export const CATEGORY_REQUIRED = 'Escolha uma categoria.'`, `CATEGORY_NAME_MAX_LENGTH = 60`, `CATEGORY_NAME_RULE = { required: 'Informe o nome da categoria.', maxLength: 60 }`. Se a mensagem genérica de `maxLength` não for "Use até 60 caracteres.", adicione a mensagem própria ao rule. Para isso, confira como `validateField` monta a mensagem e estenda-o com o mínimo.
  - Server Actions: `createCategory({ name })`, `renameCategory(id, { name })` e `deleteCategory(id)`, retornando `ActionResult` (padrão `actionResult` + `requireStringField`). Todas chamam `revalidateWorkspaceData()` e `revalidatePath('/escritorio')`.
  - `CategoryManager({ categories })`, com `categories: { id, name, productCount }[]` já ordenado pela API.
  - A página carrega `readApi('/api/office/categories')` em paralelo ao `/api/office` e renderiza `<CategoryManager>` abaixo do `OfficeManager`.

- [ ] **Step 1: Testes que falham** (`CategoryManager.test.js`, dentro de `<FeedbackProvider>`, com `next/navigation` mockado e as actions mockadas):
  - `renders categories in the given order with product counts`: há um heading "Categorias", e as linhas mostram "Pedras" e "12 produtos" ("1 produto" no singular, nada quando é 0).
  - `adds a category`: digitar no campo "Nova categoria" e clicar em "Adicionar" chama `createCategory({ name: 'Paisagismo' })`, exibe o toast "Categoria adicionada." e chama `router.refresh`.
  - `shows field error from API`: quando a action responde `errors.name`, o texto "Já existe uma categoria com esse nome." aparece sob o campo.
  - `validates locally`: enviar vazio mostra "Informe o nome da categoria." sem chamar a action.
  - `renames inline`: "Renomear Pedras" abre o campo com o valor atual. "Salvar" chama `renameCategory(id, { name })` e exibe o toast "Categoria renomeada."; "Cancelar" restaura.
  - `confirms delete with product count`: "Apagar Pedras" abre o confirm com o texto "Apagar a categoria Pedras? 12 produtos continuam com ela, mas ela some dos filtros.". Ao confirmar, chama `deleteCategory(id)` e exibe o toast "Categoria apagada.". Com 0 produtos, o texto é só "Apagar a categoria Paisagismo?".
  - Em `actions.test.js`: cada action chama o endpoint e o método certos e rejeita input que não é string.
- [ ] **Step 2:** Rode `npx vitest run components/escritorio`. Esperado: FAIL.
- [ ] **Step 3:** Implemente com `useApiForm` + `TextInput` + `Button` (sem classes novas além do necessário, usando variáveis de `app.css`). O rename é um `useApiForm` por linha em edição.
- [ ] **Step 4:** Rode `npx vitest run components/escritorio && npm run lint`. Esperado: PASS.
- [ ] **Step 5:** Commit (com autorização) com a mensagem `Manage product categories on the office page.`

### Task 6: Categoria no formulário de produto

**Files:**
- Modify: `ui/nextjs/components/produtos/ProductForm.js`, `components/produtos/product-values.js`, `app/(app)/(admin)/listas/[id]/produtos/novo/page.js`, `app/(app)/(admin)/listas/[id]/produtos/[produtoId]/editar/page.js`, `components/listas/queries.server.js` (JSDoc de `ProductResponse` + `category`)
- Test: `ProductForm.test.js`, `product-values.test.js`

**Interfaces:**
- Consumes: `CATEGORY_REQUIRED` (Task 5), `GET /api/office/categories` (Task 4) e `product.category` (Task 3).
- Produces: `ProductForm({ listId, product, rooms, categories, defaultRoomId })`, com `categories: { id, name }[]` ativo e ordenado. A chave do form é `categoryId`. `toProductRequest` inclui `categoryId: values.categoryId`, e o `productFieldMap` mapeia `categoryId: 'categoryId'`.

- [ ] **Step 1: Testes que falham:**
  - `product-values.test.js`: `toProductRequest({...values, categoryId: 'c1'}).categoryId === 'c1'`.
  - `ProductForm.test.js`:
    - `requires a category`: enviar sem categoria mostra "Escolha uma categoria." e não chama `saveProduct`.
    - `offers active categories in order with no default`: o select "Categoria" tem o placeholder "Selecione" selecionado, seguido das categorias recebidas.
    - `keeps a deleted current category`: com `product.category = { id: 'x', name: 'Pedras', deleted: true }`, existe a opção "Pedras (removida)" selecionada, e salvar envia `categoryId: 'x'`.
    - `sends the chosen category`: escolher "Luminotécnica" faz `saveProduct` receber o `categoryId` dela.
    - Fluxo de importação: depois do preview, a categoria continua vazia e obrigatória.
- [ ] **Step 2:** Rode `npx vitest run components/produtos`. Esperado: FAIL.
- [ ] **Step 3:** Implemente: o `Select` "Categoria" (placeholder "Selecione") fica logo após "Ambiente", e a regra `categoryId: { required: CATEGORY_REQUIRED }`. As duas páginas fazem `Promise.all([getList(id), readApi('/api/office/categories')])` e passam `categories`. Opções = `categories`, mais a categoria atual do produto marcada como `"${name} (removida)"` quando `deleted`.
- [ ] **Step 4:** Rode `npx vitest run components/produtos && npm run lint`. Esperado: PASS.
- [ ] **Step 5:** Commit (com autorização) com a mensagem `Choose a category when saving a product.`

### Task 7: Filtro por categoria e rótulo nas telas de itens

**Files:**
- Create: `ui/nextjs/lib/category-filter.js`, `ui/nextjs/lib/category-filter.test.js`
- Modify: `components/lista/ShoppingList.js`, `components/lista/RoomTable.js`, `components/lista/ClientView.js`, `components/client-shopping/ClientShoppingList.js`, `app/styles/lista.css` (marcar com comentário "novo")
- Modify tests/fixtures: `ShoppingList.test.js`, `RoomTable.test.js`, `ClientShoppingList.test.js` e outras fixtures de produto renderizadas em linhas (adicione `category`)

**Interfaces:**
- Consumes: `product.category: { id, name, deleted }` (Task 3).
- Produces:
  - `categoryOptions(rooms) → { value: string, label: string }[]`: categorias **não apagadas** presentes em qualquer produto de `rooms`, sem repetir, ordenadas com `a.label.localeCompare(b.label, 'pt-BR', { sensitivity: 'base' })`.
  - `matchesCategory(product, categoryId) → boolean`: `!categoryId || product.category.id === categoryId`.
  - `useCategoryFilter(rooms) → [categoryId, setCategoryId, options]`: estado local que volta a `''` quando o id selecionado não está mais em `options` (Review Focus 5). Pode morar em `lib/category-filter.js` ou num hook em `components/lista/`; escolha um lugar só.

- [ ] **Step 1: Testes que falham:**
  - `category-filter.test.js`: `categoryOptions` ignora apagadas, remove duplicatas e ordena "Acústica" < "Elétrica" < "luminotécnica" < "Outros". `matchesCategory` aceita `''` como "todas".
  - `ShoppingList.test.js` (modo edição):
    - `filters items by category`: escolher "Luminotécnica" no select "Categoria" mostra só os produtos dela, e os ambientes sem nenhum deles ficam ocultos.
    - `offers only categories present in the list`: as opções são "Todas as categorias" mais as presentes, sem "Acústica".
    - `combines with status filter and keeps category`: "Luminotécnica" + "Pendentes" com todas compradas mostra "Nenhum item desta categoria com esse status.". Voltar para "Todos" mantém "Luminotécnica" selecionada.
    - `falls back to all when category disappears` (Review Focus 5): o rerender com props sem produtos dessa categoria deixa o select em "Todas as categorias" e mostra todos os itens.
    - `shows the category under each item name`.
    - `client preview has no category filter`: no modo "Ver como cliente", não há o select "Categoria".
  - `ClientShoppingList.test.js`: os mesmos cenários de filtrar, combinar e exibir o rótulo.
- [ ] **Step 2:** Rode `npx vitest run lib/category-filter.test.js components/lista components/client-shopping`. Esperado: FAIL.
- [ ] **Step 3:** Implemente: `Select` com `label="Categoria"`, `placeholder="Todas as categorias"` (valor `''`) e `options` de `categoryOptions`, na `listbar` ao lado do `Segmented`. Só aparece quando `stats.totalProducts > 0`, e no admin só no modo edição. Combine `matches` de status com `matchesCategory`. Mantenha `showAdd` do `RoomTable` só quando os dois filtros estão em "todos". Rótulo: `<span className="ro-cat">{product.category.name}</span>` sob o nome, em `RoomTable`, `ClientView` e `ClientShoppingList`. CSS `.ro-cat` em `lista.css`, com fonte menor e cor de texto secundária já existente.
- [ ] **Step 4:** Rode `npm test && npm run lint`. Esperado: PASS (só os 2 warnings `no-img-element` conhecidos).
- [ ] **Step 5:** Commit (com autorização) com a mensagem `Filter list items by product category.`

### Task 8: Verificação final

- [ ] **Step 1:** Em `api/`, rode `./mvnw verify`. Esperado: BUILD SUCCESS.
- [ ] **Step 2:** Em `ui/nextjs/`, rode `npm test && npm run lint`. Esperado: PASS.
- [ ] **Step 3:** Pare o dev server e rode `npm run build`. Esperado: o build conclui e lista `/minhas-listas` e `/minhas-listas/[id]`.
- [ ] **Step 4:** Rodada manual curta (skill `run`, se disponível): no admin, criar "Paisagismo" em Escritório, criar um produto nela, filtrar na lista e apagar a categoria (o produto continua, sem a opção no filtro). Como cliente, abrir `/minhas-listas/[id]` e filtrar.
