# Grupos de categorias e tags de produto — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add fixed category groups (`Civil` and `Ambientação`) above per-office product categories, expand default categories to 22 (14 Civil + 8 Ambientação with `Outros` in both), and add per-office product tags (pre-seeded with `Material`, `Insumo`, `Frete`, `Mão de obra`) assignable to products and filterable in admin and client shopping lists.

**Architecture:** Evolve `product_categories` with a fixed `CategoryGroup` enum column (`CIVIL`, `AMBIENTACAO`) and per-group uniqueness `(office_id, category_group, name_key)`, keeping `products.category_id` as the single source of truth for a product's group. Mirror `ProductCategory` with `ProductTag` (`product_tags` + `product_tag_assignments`, soft delete via `deleted_at`, office-seed trigger, `/api/office/tags` CRUD) and integrate cascading Group→Category selection, multi-select tags, item badges, and list filters across the Next.js UI.

**Tech Stack:** Java 25, Spring Boot 4.1, PostgreSQL 18, Flyway, Testcontainers/MockMvcTester; Next.js 15 (App Router), React 19, plain JS, Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-21-category-groups-and-tags-design.md`

## Global Constraints

- **Language rule:** All user-facing copy and UI routes are Brazilian Portuguese; all code (identifiers, props, test names, comments, API endpoints, JSON fields) is English.
- **Fixed groups & order:** `CIVIL` (`"Civil"`) first, `AMBIENTACAO` (`"Ambientação"`) second. Not editable, not deletable.
- **Initial categories (22):**
  - `CIVIL` (14): Pedras, Louças e metais, Vidros e espelhos, Esquadrias, Pisos, revestimentos e rodapés, Elétrica, Hidráulica, Luminotécnica, Climatização, Acessibilidade, Forros, Acústica, Tintas e texturas, Outros.
  - `AMBIENTACAO` (8): Marcenaria, Mobiliário solto, Eletrodomésticos, Equipamentos, Iluminação decorativa, Adornos, Têxteis, Outros.
- **Initial tags (4):** `Material`, `Insumo`, `Frete`, `Mão de obra` (no parenthetical text).
- **pt-BR alphabetical sorting:** API uses `Collator.getInstance(Locale.forLanguageTag("pt-BR"))` with `Collator.PRIMARY`; UI uses `localeCompare('pt-BR', { sensitivity: 'base' })`.
- **Aligned validation messages (`ErrorMessages.java` ↔ `ui/nextjs/lib/validation.js`):**
  - `CATEGORY_GROUP_REQUIRED`: `"Escolha um grupo."`
  - `CATEGORY_NAME_IN_USE`: `"Já existe uma categoria com esse nome neste grupo."`
  - `TAG_NAME_REQUIRED`: `"Informe o nome da tag."`
  - `TAG_NAME_TOO_LONG`: `"Use até 60 caracteres."`
  - `TAG_NAME_IN_USE`: `"Já existe uma tag com esse nome."`
  - `TAG_NOT_IN_OFFICE`: `"Escolha apenas tags do escritório."`
  - `TAGS_TOO_MANY`: `"Adicione no máximo 20 tags."`
- **API & DB rules:** Never edit existing Flyway migrations (`V1`–`V13`). Every resource is office-scoped (other office → 404). No Lombok/MapStruct. `Product.MAX_TAGS = 20`. `PrintSheet` remains unchanged.
- **UI rules:** Colors only from CSS variables in `app/styles/app.css`; additions to `app/styles/lista.css` marked with `/* novo */`. No test IDs; query by role/label in Portuguese.
- **Quality gate:** Run `code-quality-reviewer` custom subagent on every implementation task (mandatory per user global rules, in addition to any superpowers reviewers). Do not stage or touch unrelated `README.md` or `deploy/`.

## Review Focus

1. **V14 migration idempotency on customized production offices:** An existing office may already have created `"Climatização"`, `"Iluminação decorativa"`, custom categories, or deleted `"Outros"` before V14 runs — V14 must classify them cleanly without unique-key failures (`Task 1`).
2. **List `Grupo` filter when a product's category was soft-deleted:** A list whose only `Civil` item has a deleted category must still offer `Civil` in `Grupo` (while hiding the deleted category from `Categoria`), and filtering by `Civil` must show that item (`Task 6`).
3. **Malformed `tagIds` payloads (sparse arrays, non-UUIDs, null elements, duplicates, >20 tags):** Server action `saveProduct` must reject sparse/non-UUID `tagIds` before fetching (`Task 5`), and API must reject `null` elements / >20 tags with 400 and deduplicate repeated UUIDs (`Task 3`).
4. **Editing a product with a deleted category and switching `Grupo` back and forth:** Changing `Grupo` clears `categoryId` so a `Civil` category cannot submit under `Ambientação`; returning to the original group still offers `"Nome (removida)"` (`Task 5`).
5. **Concurrent tag creation & restoring soft-deleted tags with attached products:** Office-row locking prevents duplicate-key 500s on concurrent creates (`Task 2`), and restoring a deleted tag keeps its `product_tag_assignments` and `productCount` intact (`Task 3`).

---

### Task 1: Flyway `V14`, `CategoryGroup` Enum, and Grouped `ProductCategory` API

**Files:**
- Create: `api/src/main/resources/db/migration/V14__add_category_groups_and_product_tags.sql`
- Create: `api/src/main/java/br/com/fluiar/selecao/model/CategoryGroup.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRenameRequest.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/ProductCategory.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRequest.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryResponse.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRef.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/repository/ProductCategoryRepository.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductCategoryService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/controller/ProductCategoryController.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/support/ApiIntegrationTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/repository/ProductCategoryMigrationTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/controller/ProductCategoryControllerTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/repository/SummaryQueriesTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/service/ClientShoppingListServiceTest.java`

**Interfaces:**
- Consumes: Existing `V10__add_product_categories.sql` schema, `OfficeRepository.lockById`, `ProductRepository.countByCategoryId`.
- Produces:
  - DB schema from `V14`: `product_categories.category_group`, `uk_product_categories_office_group_key`, updated `seed_product_categories(uuid)`, `product_tags`, `product_tag_assignments`, `seed_product_tags(uuid)`, trigger `trg_offices_seed_product_tags`.
  - `CategoryGroup` enum (`CIVIL`, `AMBIENTACAO`).
  - `ProductCategory(UUID officeId, CategoryGroup group, String name)` and `getGroup()`.
  - `ProductCategoryRequest(CategoryGroup group, String name)` and `ProductCategoryRenameRequest(String name)`.
  - `ProductCategoryResponse(UUID id, CategoryGroup group, String name, long productCount)`.
  - `ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted)`.
  - `ProductCategoryRepository.findByOfficeIdAndGroupAndNameKey(UUID officeId, CategoryGroup group, String nameKey)`.
  - `ApiIntegrationTest.categoryId(TestSession, CategoryGroup, String)` (and `categoryId(TestSession, String)` resolving unambiguously or defaulting `"Outros"` to `AMBIENTACAO`).

- [ ] **Step 1: Write failing migration and category controller tests**

Update `ProductCategoryMigrationTest.java`:
- `newOfficeGetsTwentyTwoGroupedCategoriesAndFourDefaultTags()`: asserts 14 `CIVIL` names, 8 `AMBIENTACAO` names, and 4 `product_tags` (`Material`, `Insumo`, `Frete`, `Mão de obra`), with `name_key` matching `ProductCategory.keyOf(name)`.
- `migratingFromV13ClassifiesExistingAndCustomCategoriesSafely()`: migrates an isolated schema to V13, inserts an office + existing product in `Outros` + a custom category `"Paisagismo"` + a pre-existing `"Climatização"` + soft-deletes nothing (and tests another office with soft-deleted `"Outros"`), migrates to V14, and asserts:
  - 12 existing Civil names + pre-existing `"Climatização"` have `category_group = 'CIVIL'`.
  - 6 existing Ambientação names + `"Outros"` + `"Paisagismo"` have `category_group = 'AMBIENTACAO'`.
  - New `CIVIL` `"Outros"` and `AMBIENTACAO` `"Iluminação decorativa"` exist; the existing product still points to `AMBIENTACAO` `"Outros"`.
  - All 4 default tags exist in `product_tags`.

Update `ProductCategoryControllerTest.java`:
- `listsActiveCategoriesOrderedByGroupThenPortugueseAlphabeticalOrder()`: asserts 22 entries, first 14 all have `group == "CIVIL"` (`Acessibilidade` .. `Vidros e espelhos`), last 8 all have `group == "AMBIENTACAO"` (`Adornos` .. `Têxteis`).
- `createsCategoryInGroupAndAllowsSameNameInOtherGroup()`: `POST` `{ group: "CIVIL", name: "Paisagismo" }` → 201 with `group: "CIVIL"`, and `POST` `{ group: "AMBIENTACAO", name: "Paisagismo" }` → 201 with `group: "AMBIENTACAO"`; duplicate in same group → 409 with `"Já existe uma categoria com esse nome neste grupo."`.
- `rejectsMissingGroup()`: `POST` `{ name: "Paisagismo" }` → 400 with `errors.group == "Escolha um grupo."`.
- `renameKeepsGroupAndChecksConflictOnlyWithinSameGroup()`: renaming `Pedras` (CIVIL) to `"Marcenaria"` (exists only in AMBIENTACAO) succeeds (200, keeps `group: "CIVIL"`); renaming `Pedras` to `"Forros"` (exists in CIVIL, active or deleted) returns 409.
- Update `requestCreate` to pass `group` and update `ApiIntegrationTest`, `SummaryQueriesTest`, `ClientShoppingListServiceTest` call sites.

- [ ] **Step 2: Run tests to verify they fail**

Run from `api/`:
`./mvnw test -Dtest=ProductCategoryMigrationTest,ProductCategoryControllerTest`
Expected: FAIL (compile/assertion failure because `CategoryGroup` and `V14` do not exist yet).

- [ ] **Step 3: Create `V14__add_category_groups_and_product_tags.sql`**

Implement in `api/src/main/resources/db/migration/V14__add_category_groups_and_product_tags.sql`:
1. Add `category_group varchar(20)` to `product_categories`.
2. Backfill `'CIVIL'` for the 13 Civil keys (`pedras`, `loucas e metais`, `vidros e espelhos`, `esquadrias`, `pisos, revestimentos e rodapes`, `eletrica`, `hidraulica`, `luminotecnica`, `climatizacao`, `acessibilidade`, `forros`, `acustica`, `tintas e texturas`) and `'AMBIENTACAO'` where `category_group is null`.
3. Set `category_group not null`, add `ck_product_categories_group check (category_group in ('CIVIL', 'AMBIENTACAO'))`, drop `uk_product_categories_office_key`, add `uk_product_categories_office_group_key unique (office_id, category_group, name_key)`.
4. Backfill missing defaults (`CIVIL`/`Climatização`, `CIVIL`/`Outros`, `AMBIENTACAO`/`Iluminação decorativa`, `AMBIENTACAO`/`Outros`) for all `offices` with `on conflict (office_id, category_group, name_key) do nothing`.
5. `create or replace function seed_product_categories(p_office uuid)` inserting all 22 `(category_group, name, name_key)` rows with `on conflict (office_id, category_group, name_key) do nothing`.
6. Create `product_tags` (`id`, `office_id`, `name`, `name_key`, `deleted_at`, `created_at`, `updated_at`, `uk_product_tags_office_key unique (office_id, name_key)`), `product_tag_assignments` (`product_id references products(id) on delete cascade`, `tag_id references product_tags(id)`, `primary key (product_id, tag_id)`, index `ix_product_tag_assignments_tag_id`), `seed_product_tags(p_office uuid)` seeding `Material`, `Insumo`, `Frete`, `Mão de obra`, backfill `select seed_product_tags(id) from offices`, and trigger `trg_offices_seed_product_tags`.

- [ ] **Step 4: Implement `CategoryGroup` and update `ProductCategory` layers**

- `CategoryGroup`: enum with `CIVIL`, `AMBIENTACAO`.
- `ErrorMessages`: add `CATEGORY_GROUP_REQUIRED = "Escolha um grupo."` and update `CATEGORY_NAME_IN_USE = "Já existe uma categoria com esse nome neste grupo."`.
- `ProductCategory`: add `@Column(name = "category_group", nullable = false) @Enumerated(EnumType.STRING) private CategoryGroup group;`, constructor `ProductCategory(UUID officeId, CategoryGroup group, String name)`, getter `getGroup()`.
- `ProductCategoryRequest(@NotNull(message = ErrorMessages.CATEGORY_GROUP_REQUIRED) CategoryGroup group, @NotBlank(message = ErrorMessages.CATEGORY_NAME_REQUIRED) @Size(max = ProductCategory.NAME_MAX_LENGTH, message = ErrorMessages.CATEGORY_NAME_TOO_LONG) String name)` (trim `name` via `Inputs.text`).
- `ProductCategoryRenameRequest(@NotBlank(message = ErrorMessages.CATEGORY_NAME_REQUIRED) @Size(max = ProductCategory.NAME_MAX_LENGTH, message = ErrorMessages.CATEGORY_NAME_TOO_LONG) String name)` (trim `name` via `Inputs.text`).
- `ProductCategoryResponse(UUID id, CategoryGroup group, String name, long productCount)` and `ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted)`.
- `ProductCategoryRepository`: replace `findByOfficeIdAndNameKey` with `findByOfficeIdAndGroupAndNameKey(UUID officeId, CategoryGroup group, String nameKey)` and include `c.group` in `findActiveSummaries`.
- `ProductCategoryService`: sort `list` by `Comparator.comparing(ProductCategoryResponse::group).thenComparing(ProductCategoryResponse::name, collator)` (enum declaration order puts `CIVIL` before `AMBIENTACAO`); scope `create` and `rename` lookups by `(officeId, group, nameKey)`.
- `ProductCategoryController`: `PUT /{id}` takes `ProductCategoryRenameRequest`.

- [ ] **Step 5: Run affected API tests and verify they pass**

Run from `api/`:
`./mvnw test -Dtest=ProductCategoryMigrationTest,ProductCategoryControllerTest,SummaryQueriesTest,ClientShoppingListServiceTest,ProductControllerTest,ClientShoppingListControllerTest`
Expected: `BUILD SUCCESS`, 0 failures, 0 errors.

- [ ] **Step 6: Commit**

```bash
git add api/src/main/resources/db/migration/V14__add_category_groups_and_product_tags.sql \
  api/src/main/java/br/com/fluiar/selecao/model/CategoryGroup.java \
  api/src/main/java/br/com/fluiar/selecao/model/ProductCategory.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRequest.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRenameRequest.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryResponse.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRef.java \
  api/src/main/java/br/com/fluiar/selecao/repository/ProductCategoryRepository.java \
  api/src/main/java/br/com/fluiar/selecao/service/ProductCategoryService.java \
  api/src/main/java/br/com/fluiar/selecao/controller/ProductCategoryController.java \
  api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java \
  api/src/test/java/br/com/fluiar/selecao/
git commit -m "Add fixed category groups and V14 schema migration."
```

---

### Task 2: `ProductTag` Entity and `/api/office/tags` CRUD API

**Files:**
- Create: `api/src/main/java/br/com/fluiar/selecao/model/ProductTag.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRequest.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ProductTagResponse.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRef.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/repository/ProductTagRepository.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/service/ProductTagService.java`
- Create: `api/src/main/java/br/com/fluiar/selecao/controller/ProductTagController.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Product.java` (map `@ManyToMany` `tags` to `product_tag_assignments` so `ProductTagRepository` JPQL queries compile and validate cleanly)
- Modify: `api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/support/ApiIntegrationTest.java` (add `tagId(TestSession, String)`)
- Create: `api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java`

**Interfaces:**
- Consumes: `product_tags` and `product_tag_assignments` tables from Task 1 (`V14`), `OfficeRepository.lockById`.
- Produces:
  - `ProductTag` entity (`NAME_MAX_LENGTH = 60`, `keyOf(String)`, `getId()`, `getOfficeId()`, `getName()`, `isDeleted()`, `rename(String)`, `delete(Instant)`, `restore(String)`).
  - `ProductTagRef(UUID id, String name, boolean deleted)` with `ProductTagRef.of(ProductTag)`.
  - `ProductTagRepository`: `findByIdInAndOfficeIdAndDeletedAtIsNull(Collection<UUID> ids, UUID officeId)`, `findActiveSummaries(UUID officeId)`, `countProducts(UUID tagId)`.
  - Endpoints `/api/office/tags` (`GET`, `POST`, `PUT /{id}`, `DELETE /{id}` — `ADMIN` only).
  - `Product.getTags()` backed by `product_tag_assignments`.
  - `ApiIntegrationTest.tagId(TestSession, String)`.

- [ ] **Step 1: Write failing `ProductTagControllerTest`**

Create `ProductTagControllerTest.java` extending `ApiIntegrationTest` covering:
- `listsActiveTagsInPortugueseAlphabeticalOrder()`: asserts 4 default tags in pt-BR order `["Frete", "Insumo", "Mão de obra", "Material"]` with `productCount == 0`.
- `createsTagAndListsIt()`: `POST /api/office/tags` `{ name: "Montagem" }` → 201.
- `rejectsBlankAndTooLongNames()`: `""` → 400 `"Informe o nome da tag."`; 61 chars → 400 `"Use até 60 caracteres."`.
- `rejectsDuplicateOfActiveIgnoringCaseAndAccents()`: `"mao de obra"`, `"MÃO DE OBRA "` → 409 `"Já existe uma tag com esse nome."`.
- `recreatingDeletedTagRestoresIt()`: delete `Frete`, `POST` `"frete"` → 201 returning original UUID and `"frete"`.
- `renamesTagAndChecksConflictsAgainstActiveAndDeleted()`: rename `Frete` → `"Entrega"` (200); rename to `"FRETE"` (case change, 200); rename to `"material"` → 409; delete `Insumo`, rename to `"Insumo"` → 409.
- `deleteHidesTagFromListAndSecondDeleteIs404()`.
- `concurrentCreatesWithSameNameYieldOneRow()`: using `requestsDuringConcurrentTransaction` locking `offices`, asserting `[CREATED, CONFLICT]` and count 1 in `product_tags`.
- `anotherOfficeTagIs404()`: rename/delete another office's tag → 404.
- `clientAccountIsForbidden()`: client `GET /api/office/tags` → 403.

- [ ] **Step 2: Run test to verify it fails**

Run from `api/`:
`./mvnw test -Dtest=ProductTagControllerTest`
Expected: FAIL (compile error — `ProductTag` and `/api/office/tags` do not exist).

- [ ] **Step 3: Implement `ProductTag`, repository, service, controller, and `Product.tags` mapping**

- `ErrorMessages`: add `TAG_NAME_REQUIRED = "Informe o nome da tag."`, `TAG_NAME_TOO_LONG = "Use até 60 caracteres."`, `TAG_NAME_IN_USE = "Já existe uma tag com esse nome."`, `TAG_NOT_IN_OFFICE = "Escolha apenas tags do escritório."`, `TAGS_TOO_MANY = "Adicione no máximo 20 tags."`.
- `ProductTag`: mirrors `ProductCategory` (without `group`), reusing the exact NFD accent-stripping normalization in `ProductTag.keyOf(String)`.
- `Product`: add `@ManyToMany(fetch = FetchType.LAZY) @JoinTable(name = "product_tag_assignments", joinColumns = @JoinColumn(name = "product_id"), inverseJoinColumns = @JoinColumn(name = "tag_id")) private Set<ProductTag> tags = new LinkedHashSet<>();` and `getTags()`.
- `ProductTagRepository`:
  - `findActiveForUpdate(UUID id, UUID officeId)` (`PESSIMISTIC_WRITE`, `deletedAt is null`).
  - `findByOfficeIdAndNameKey(UUID officeId, String nameKey)`.
  - `findByIdInAndOfficeIdAndDeletedAtIsNull(Collection<UUID> ids, UUID officeId)`.
  - `findActiveSummaries(UUID officeId)`: `select new br.com.fluiar.selecao.dto.ProductTagResponse(t.id, t.name, (select count(p.id) from Product p join p.tags pt where pt = t)) from ProductTag t where t.officeId = :officeId and t.deletedAt is null`.
  - `countProducts(UUID tagId)`: `select count(p.id) from Product p join p.tags t where t.id = :tagId`.
- `ProductTagService`: mirrors `ProductCategoryService` (locks office row on `create` and `rename`, sorts `list` with pt-BR `Collator.PRIMARY`, soft-deletes using injected `Clock`).
- `ProductTagController` at `@RequestMapping("/api/office/tags")`.

- [ ] **Step 4: Run test to verify it passes**

Run from `api/`:
`./mvnw test -Dtest=ProductTagControllerTest`
Expected: `BUILD SUCCESS`, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add api/src/main/java/br/com/fluiar/selecao/model/ProductTag.java \
  api/src/main/java/br/com/fluiar/selecao/model/Product.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRequest.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductTagResponse.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRef.java \
  api/src/main/java/br/com/fluiar/selecao/repository/ProductTagRepository.java \
  api/src/main/java/br/com/fluiar/selecao/service/ProductTagService.java \
  api/src/main/java/br/com/fluiar/selecao/controller/ProductTagController.java \
  api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java \
  api/src/test/java/br/com/fluiar/selecao/support/ApiIntegrationTest.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java
git commit -m "Add office product tags API."
```

---

### Task 3: Product & Client List Tag Assignment (`ProductService`, DTOs, Full API Verify)

**Files:**
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Product.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductRequest.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductResponse.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ClientListDetailResponse.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductService.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java`
- Modify: `api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java`

**Interfaces:**
- Consumes: `ProductTag`, `ProductTagRef`, `ProductTagRepository` from Task 2; `ProductCategoryRef` with `group` from Task 1.
- Produces:
  - `ProductRequest(..., @Size(max = Product.MAX_TAGS, message = ErrorMessages.TAGS_TOO_MANY) List<@NotNull UUID> tagIds)` (nullable → `List.of()`, deduplicated preserving order).
  - `ProductResponse(..., List<ProductTagRef> tags)` (sorted pt-BR).
  - `ClientListDetailResponse.ClientProduct(..., List<ProductTagRef> tags)` (sorted pt-BR).
  - `Product.replaceTags(Collection<ProductTag> tags)` (keeps existing `Product` constructors compiling or updates `update(...)` cleanly).

- [ ] **Step 1: Write failing product, client list, and tag count tests**

Add to `ProductControllerTest.java`:
- `createsProductWithoutTagsReturningEmptyTagList()` and `createsProductWithMultipleTagsSortedInPortugueseAndDeduplicated()`: sends `[materialId, freteId, maoDeObraId, freteId]`, asserts response `tags[*].name` is `["Frete", "Mão de obra", "Material"]` and `category.group` is `"AMBIENTACAO"`.
- `rejectsNullTagElementAndMoreThanTwentyTags()`: `[null]` → 400; 21 distinct tags → 400 on `errors.tagIds` (`"Adicione no máximo 20 tags."`).
- `rejectsDeletedOrOtherOfficeTagOnCreate()`: deleted tag → 400 on `errors.tagIds` (`"Escolha apenas tags do escritório."`); another office's tag → 400 on `errors.tagIds`.
- `updateAllowsKeepingOrRemovingDeletedTagButRejectsAddingDeletedTag()`: create product with `Frete`, soft-delete `Frete`, update keeping `Frete` → 200 with `tags[0].deleted == true`; update adding soft-deleted `Insumo` → 400 on `errors.tagIds`; update removing `Frete` (`tagIds: []`) → 200 with `tags == []`.

Add to `ClientShoppingListControllerTest.java`:
- Assert `$.rooms[0].products[0].category.group` and `$.rooms[0].products[0].tags` (sorted pt-BR, including `deleted` flag when a tag is soft-deleted).

Add to `ProductTagControllerTest.java`:
- `productCountCountsProductsAndSurvivesDeleteAndRestore()`: attach `Frete` to 2 products, verify `GET /api/office/tags` shows `productCount == 2`, soft-delete `Frete`, recreate `"frete"`, verify `productCount == 2`.

- [ ] **Step 2: Run tests to verify they fail**

Run from `api/`:
`./mvnw test -Dtest=ProductControllerTest,ClientShoppingListControllerTest,ProductTagControllerTest`
Expected: FAIL (product endpoints ignore/lack `tagIds` and `tags`).

- [ ] **Step 3: Implement tag resolution and DTO serialization**

- `Product`: add `public static final int MAX_TAGS = 20;` and `public void replaceTags(Collection<ProductTag> tags)` (clears and adds all).
- `ProductRequest`: add `@Size(max = Product.MAX_TAGS, message = ErrorMessages.TAGS_TOO_MANY) List<@NotNull UUID> tagIds`; in compact constructor, when `tagIds == null` set `List.of()`, else deduplicate while preserving any `null` elements so `@NotNull` Bean Validation rejects them (`tagIds.stream().distinct().toList()` — note `Stream.distinct()` handles `null` safely!).
- `ProductService`: inject `ProductTagRepository`; add `tagsFor(UUID officeId, List<UUID> tagIds, Product current)`:
  - If `tagIds.isEmpty()`, return `List.of()`.
  - Partition against `current`'s already-attached tags by ID: kept tags pass even if deleted; remaining IDs are loaded via `tagRepository.findByIdInAndOfficeIdAndDeletedAtIsNull(newIds, officeId)` and if `found.size() != newIds.size()` throw `ApiException.invalidField("tagIds", ErrorMessages.TAG_NOT_IN_OFFICE)`.
  - Call `product.replaceTags(...)` on `create` and `update`.
- `ProductTagRef`: add static `List<ProductTagRef> sortedOf(Collection<ProductTag> tags)` using pt-BR `Collator.PRIMARY`.
- `ProductResponse` and `ClientListDetailResponse.ClientProduct`: include `ProductTagRef.sortedOf(product.getTags())`.

- [ ] **Step 4: Run full API verification (`./mvnw verify`)**

Run from `api/`:
`./mvnw verify`
Expected: `BUILD SUCCESS`, 0 failures, 0 errors, 0 skipped.

- [ ] **Step 5: Commit**

```bash
git add api/src/main/java/br/com/fluiar/selecao/model/Product.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductRequest.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ProductResponse.java \
  api/src/main/java/br/com/fluiar/selecao/dto/ClientListDetailResponse.java \
  api/src/main/java/br/com/fluiar/selecao/service/ProductService.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java
git commit -m "Support optional product tags on products and client lists."
```

---

### Task 4: UI Group Helpers, Fixtures, and `/escritorio` (`CategoryManager` + `TagManager`)

**Files:**
- Create: `ui/nextjs/lib/category-groups.js`
- Create: `ui/nextjs/lib/category-groups.test.js`
- Modify: `ui/nextjs/lib/validation.js`
- Modify: `ui/nextjs/test-support/fixtures.js`
- Modify: `ui/nextjs/components/listas/queries.server.js`
- Modify: `ui/nextjs/components/escritorio/actions.js`
- Modify: `ui/nextjs/components/escritorio/actions.test.js`
- Modify: `ui/nextjs/components/escritorio/CategoryManager.js`
- Modify: `ui/nextjs/components/escritorio/CategoryManager.test.js`
- Create: `ui/nextjs/components/escritorio/TagManager.js`
- Create: `ui/nextjs/components/escritorio/TagManager.test.js`
- Modify: `ui/nextjs/app/(app)/(admin)/escritorio/page.js`
- Modify: `ui/nextjs/app/(app)/(admin)/escritorio/page.test.js`

**Interfaces:**
- Consumes: API `/api/office/categories` (`{ id, group, name, productCount }`) and `/api/office/tags` (`{ id, name, productCount }`) from Tasks 1–2.
- Produces:
  - `ui/nextjs/lib/category-groups.js`: `CATEGORY_GROUPS` (`[{ value: 'CIVIL', label: 'Civil' }, { value: 'AMBIENTACAO', label: 'Ambientação' }]`), `isCategoryGroup(value)`, `categoryGroupLabel(group)`, `formatCategoryLabel(category)` (`"${label} · ${category.name}"`).
  - `ui/nextjs/lib/validation.js`: `CATEGORY_GROUP_REQUIRED`, `TAG_NAME_MAX_LENGTH`, `TAG_NAME_RULE`.
  - `ui/nextjs/test-support/fixtures.js`: `PRODUCT.category.group = 'AMBIENTACAO'`, `PRODUCT.tags = []`, `CLIENT_PRODUCT.tags = []`, `CATEGORIES` with `group`, `TAGS` fixture array.
  - `ui/nextjs/components/escritorio/actions.js`: `createCategory({ group, name })`, `renameCategory(id, { name })`, `deleteCategory(id)`, `createTag({ name })`, `renameTag(id, { name })`, `deleteTag(id)`.

- [ ] **Step 1: Write failing tests for group helpers, `/escritorio` actions, `CategoryManager`, `TagManager`, and `escritorio/page.js`**

- `lib/category-groups.test.js`: verifies fixed order `Civil` → `Ambientação`, `isCategoryGroup`, `categoryGroupLabel`, `formatCategoryLabel`.
- `components/escritorio/actions.test.js`: verifies `createCategory({ group: 'CIVIL', name: 'Pedras' })` sends `{ group, name }` and rejects missing/invalid `group`; verifies `createTag`, `renameTag`, `deleteTag` endpoints, methods, invalid input/ID guards, and revalidation (`/escritorio` + `/perfis`).
- `components/escritorio/CategoryManager.test.js`: updates fixtures to include `group`; asserts `Civil` and `Ambientação` headings appear in order without edit/delete buttons on groups, categories render under their group, adding a category in `Civil` calls `createCategory({ group: 'CIVIL', name })` and adding in `Ambientação` calls `createCategory({ group: 'AMBIENTACAO', name })`, all input IDs stay unique with rename open.
- `components/escritorio/TagManager.test.js`: mirrors `CategoryManager.test.js` for tags (renders with counts, adds tag, validates empty & >60 chars locally, shows API field error, renames inline, cancels rename, confirms delete with singular/plural/zero product count, unique IDs).
- `app/(app)/(admin)/escritorio/page.test.js`: expects parallel `GET /api/office`, `/api/office/categories`, `/api/office/tags` and checks `TagManager` receives `tags`.

- [ ] **Step 2: Run tests to verify they fail**

Run from `ui/nextjs/`:
`npx vitest run lib/category-groups.test.js components/escritorio/ "app/(app)/(admin)/escritorio/page.test.js"`
Expected: FAIL (missing `category-groups.js`, `TagManager.js`, updated actions/manager).

- [ ] **Step 3: Implement helpers, fixtures, validation rules, actions, `CategoryManager`, `TagManager`, and `escritorio/page.js`**

- `lib/category-groups.js`: export `CATEGORY_GROUPS`, `isCategoryGroup`, `categoryGroupLabel`, `formatCategoryLabel`.
- `lib/validation.js`: export `CATEGORY_GROUP_REQUIRED = 'Escolha um grupo.'`, `TAG_NAME_MAX_LENGTH = 60`, `TAG_NAME_RULE = { required: 'Informe o nome da tag.', maxLength: 60, maxLengthMessage: 'Use até 60 caracteres.' }`.
- `test-support/fixtures.js` & `components/listas/queries.server.js`: update `PRODUCT`, `CLIENT_PRODUCT`, `CATEGORIES` (`Eletrodomésticos` → `AMBIENTACAO`, `Luminotécnica` → `CIVIL`), add `TAGS` (`Frete`, `Material`), update JSDoc typedefs.
- `components/escritorio/actions.js`: validate `group` with `isCategoryGroup(input.group)` in `createCategory`; add `createTag`, `renameTag`, `deleteTag` calling `/api/office/tags`.
- `components/escritorio/CategoryManager.js`: render two subsections (`Civil`, `Ambientação`), each with its category list and an `AddCategoryForm` keyed with `new-category-${group}-name` and label `Nova categoria em ${label}` (or scoped inside a `<section aria-labelledby>`).
- `components/escritorio/TagManager.js`: new component following `CategoryManager` conventions (`'use client'`, `useApiForm`, `useConfirm`, `useToast`).
- `app/(app)/(admin)/escritorio/page.js`: fetch `/api/office/tags` in `Promise.all` and render `<TagManager tags={tags} />`.

- [ ] **Step 4: Run focused tests and verify they pass**

Run from `ui/nextjs/`:
`npx vitest run lib/category-groups.test.js components/escritorio/ "app/(app)/(admin)/escritorio/page.test.js"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ui/nextjs/lib/category-groups.js ui/nextjs/lib/category-groups.test.js \
  ui/nextjs/lib/validation.js ui/nextjs/test-support/fixtures.js \
  ui/nextjs/components/listas/queries.server.js \
  ui/nextjs/components/escritorio/ \
  "ui/nextjs/app/(app)/(admin)/escritorio/"
git commit -m "Add category groups and tag management to the office page."
```

---

### Task 5: UI Product Form (Cascading `Grupo` → `Categoria` and Optional Multi-Select `Tags`)

**Files:**
- Modify: `ui/nextjs/components/produtos/actions.js`
- Modify: `ui/nextjs/components/produtos/actions.test.js`
- Modify: `ui/nextjs/components/produtos/product-values.js`
- Modify: `ui/nextjs/components/produtos/product-values.test.js`
- Modify: `ui/nextjs/components/produtos/ProductForm.js`
- Modify: `ui/nextjs/components/produtos/ProductForm.test.js`
- Modify: `ui/nextjs/app/(app)/(admin)/listas/[id]/produtos/novo/page.js`
- Modify: `ui/nextjs/app/(app)/(admin)/listas/[id]/produtos/[produtoId]/editar/page.js`
- Modify: `ui/nextjs/app/styles/app.css`

**Interfaces:**
- Consumes: `CATEGORY_GROUPS` from `lib/category-groups.js`, `CATEGORY_GROUP_REQUIRED` from `lib/validation.js`, `ProductRequest.tagIds` from Task 3.
- Produces:
  - `saveProduct` accepting optional `tagIds: string[]` (validated as non-sparse array of UUIDs, forwarded in POST/PUT body).
  - `toProductRequest(values, product)` including `tagIds: values.tagIds ?? []`.
  - `ProductForm` accepting `tags: { id: string, name: string }[]` (default `[]`) in addition to `categories: { id: string, group: string, name: string }[]`.

- [ ] **Step 1: Write failing tests for `produtos/actions`, `product-values`, and `ProductForm`**

- `components/produtos/actions.test.js`:
  - `saveProduct` forwards `tagIds` on create and update (and defaults omitted `tagIds` to `[]`).
  - Malformed `tagIds` table (`'tag'`, `{}`, `[null]`, `['not-uuid']`, `Array(1)` sparse array) rejected with 400 and no `fetch`.
- `components/produtos/product-values.test.js`:
  - `toProductRequest` carries `tagIds` and `productFieldMap` maps `tagIds` → `'tagIds'`.
- `components/produtos/ProductForm.test.js`:
  - Update `readApi` mock in `beforeEach` to return `CATEGORIES` for `/api/office/categories` and `TAGS` for `/api/office/tags`, and update `fillNew()` to pick `Grupo` (`AMBIENTACAO`) before `Categoria`.
  - New product: `Grupo` starts blank, `Categoria` is disabled with placeholder `"Escolha um grupo primeiro"`, submitting without `Grupo` shows `"Escolha um grupo."`.
  - Selecting `Grupo` enables `Categoria` with only that group's categories; switching `Grupo` clears `categoryId` so a `Civil` category is never submitted under `Ambientação`.
  - Editing product with a deleted `Civil` category pre-fills `Grupo = CIVIL` and `"Pedras (removida)"`; switching `Grupo` to `AMBIENTACAO` clears `categoryId`; switching back to `CIVIL` still shows `"Pedras (removida)"`.
  - Optional multi-select `Tags`: checking multiple tags sends `tagIds`; editing pre-checks existing tags including deleted tags labeled `"Antiga (removida)"` (saving keeps it; unchecking removes it); changing group/category/tags does NOT trigger manual-save confirmation for `storeSync`.
  - `NewProductPage` and `EditProductPage` load `/api/office/tags` in parallel and pass `tags` to `ProductForm`.

- [ ] **Step 2: Run tests to verify they fail**

Run from `ui/nextjs/`:
`npx vitest run components/produtos/`
Expected: FAIL (missing `Grupo` field, `tagIds` validation/forwarding, and `Tags` checkboxes).

- [ ] **Step 3: Implement `produtos/actions`, `product-values`, `ProductForm`, server pages, and CSS**

- `components/produtos/actions.js`: validate optional `input.tagIds` (`Array.isArray(input.tagIds) && Array.from(input.tagIds).every((id) => isUuid(id))` — using `Array.from` so sparse slots fail!) and include `tagIds: input.tagIds ? [...input.tagIds] : []` in `productBody`.
- `components/produtos/product-values.js`: include `tagIds: values.tagIds ?? []` in `toProductRequest` and `tagIds: 'tagIds'` in `productFieldMap`.
- `components/produtos/ProductForm.js`:
  - Add `categoryGroup: product?.category?.group || ''` and `tagIds: (product?.tags ?? []).map((t) => t.id)` to `useApiForm` initial values.
  - Add `categoryGroup: { required: CATEGORY_GROUP_REQUIRED }` to `PRODUCT_RULES`.
  - Filter `categories` by `f.values.categoryGroup`; when editing a deleted category whose `group === f.values.categoryGroup`, append `{ value: product.category.id, label: `${product.category.name} (removida)` }`.
  - Render `Select` `"Grupo"` (`CATEGORY_GROUPS`) whose `onChange` updates `categoryGroup` and clears `categoryId` to `''`; render `Select` `"Categoria"` (`disabled={!f.values.categoryGroup}`, `placeholder={f.values.categoryGroup ? 'Selecione' : 'Escolha um grupo primeiro'}`).
  - Render `<Field id="tagIds" as="span" label="Tags" optional error={f.errors.tagIds}>` with checkboxes for all active `tags` plus any deleted tags currently on `product.tags` (with `" (removida)"` suffix), toggling membership in `f.values.tagIds`.
- `app/(app)/(admin)/listas/[id]/produtos/novo/page.js` and `editar/page.js`: fetch `readApi('/api/office/tags')` in `Promise.all` and pass `tags` to `<ProductForm>`.
- `app/styles/app.css`: add compact accessible chip-checkbox styling (`.tag-picks`, `.tag-pick`) using only existing CSS variables (`--chip`, `--line`, `--sage`, `--paper`, `--ink`, `--brass`).

- [ ] **Step 4: Run focused tests and verify they pass**

Run from `ui/nextjs/`:
`npx vitest run components/produtos/`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ui/nextjs/components/produtos/ \
  "ui/nextjs/app/(app)/(admin)/listas/[id]/produtos/" \
  ui/nextjs/app/styles/app.css
git commit -m "Add cascading category groups and tag selection to the product form."
```

---

### Task 6: UI List Filters (`Grupo`, `Categoria`, `Tag`) and Item Badges (`ShoppingList`, `RoomTable`, `ClientView`, `ClientShoppingList`)

**Files:**
- Modify: `ui/nextjs/lib/category-filter.js`
- Modify: `ui/nextjs/lib/category-filter.test.js`
- Modify: `ui/nextjs/components/lista/RoomTable.js`
- Modify: `ui/nextjs/components/lista/RoomTable.test.js`
- Modify: `ui/nextjs/components/lista/ClientView.js`
- Modify: `ui/nextjs/components/lista/ShoppingList.js`
- Modify: `ui/nextjs/components/lista/ShoppingList.test.js`
- Modify: `ui/nextjs/components/client-shopping/ClientShoppingList.js`
- Modify: `ui/nextjs/components/client-shopping/ClientShoppingList.test.js`
- Modify: `ui/nextjs/app/styles/lista.css`

**Interfaces:**
- Consumes: `CATEGORY_GROUPS`, `categoryGroupLabel`, `formatCategoryLabel` from `lib/category-groups.js`; `product.category.group` and `product.tags` from API responses.
- Produces:
  - `ui/nextjs/lib/category-filter.js`: `groupOptions(rooms)`, `categoryOptions(rooms, group = '')`, `tagOptions(rooms)`, `matchesListFilters(product, { group, categoryId, tagId })`, `useListFilters(rooms)` returning `{ group, setGroup, groups, categoryId, setCategoryId, categories, tagId, setTagId, tags, hasActiveFilter }`.

- [ ] **Step 1: Write failing tests for list filter helpers, item rendering, and admin/client list screens**

- `lib/category-filter.test.js`:
  - `groupOptions` returns only groups present in `rooms`, in fixed order `Civil` → `Ambientação`, including a group whose only product has a deleted category.
  - `categoryOptions(rooms)` ignores deleted categories, sorts pt-BR, and when two active categories share a normalized name across groups (e.g., `Outros` in `CIVIL` and `AMBIENTACAO`) emits `Outros (Civil)` before `Outros (Ambientação)`.
  - `categoryOptions(rooms, 'CIVIL')` restricts to active `CIVIL` categories without the parenthetical suffix.
  - `tagOptions(rooms)` ignores deleted tags, deduplicates, and sorts pt-BR.
  - `matchesListFilters` combines `group`, `categoryId`, and `tagId` with logical AND.
- `components/lista/RoomTable.test.js`:
  - Renders `Ambientação · Eletrodomésticos` in `.ro-cat` and renders tag badges (including deleted tags attached to the item).
- `components/lista/ShoppingList.test.js`:
  - Renders `Grupo · Categoria` and tag badges in both edit mode and `ClientView` preview.
  - `Grupo` filter narrows visible items and narrows `Categoria` options; switching `Grupo` resets an incompatible `Categoria`; `Tag` select renders only when active tags exist on the list and filters items; combined empty state displays `"Nenhum item encontrado com esses filtros."`; print selection survives filter changes.
- `components/client-shopping/ClientShoppingList.test.js`:
  - Renders `Grupo · Categoria` and tag badges (including for `READER` and `EDITOR`); `Grupo`, `Categoria`, and conditional `Tag` filters work together with status and show `"Nenhum item encontrado com esses filtros."` when empty.

- [ ] **Step 2: Run tests to verify they fail**

Run from `ui/nextjs/`:
`npx vitest run lib/category-filter.test.js components/lista/ components/client-shopping/`
Expected: FAIL (missing `useListFilters`, `Grupo`/`Tag` selects, `Grupo · Categoria` label, and tag badges).

- [ ] **Step 3: Implement list filter hook, item display, and CSS**

- `lib/category-filter.js`:
  - `groupOptions(rooms)`: checks which `CATEGORY_GROUPS` appear in `product.category.group` across all rooms (even if `category.deleted`), preserves fixed `Civil` → `Ambientação` order.
  - `categoryOptions(rooms, group = '')`: collects unique non-deleted categories (filtered by `group` when non-empty); when `!group`, detects normalized-name collisions (NFD accent-stripped lowercase single-space key) and labels colliding items `${name} (${categoryGroupLabel(cat.group)})`, sorting pt-BR with `CIVIL` before `AMBIENTACAO` on ties.
  - `tagOptions(rooms)`: collects unique non-deleted tags from `product.tags ?? []`, sorted pt-BR.
  - `matchesListFilters(product, { group, categoryId, tagId })`: logical AND across `group` (`product.category.group === group`), `categoryId` (`product.category.id === categoryId`), and `tagId` (`(product.tags ?? []).some((t) => t.id === tagId)`).
  - `useListFilters(rooms)`: manages `group`, `categoryId`, `tagId` state, deriving effective values that fall back to `''` whenever the selected option disappears from its derived options (which automatically clears `categoryId` when `group` changes to one that does not contain it!).
- `components/lista/RoomTable.js`, `ClientView.js`, `ClientShoppingList.js`:
  - Show `formatCategoryLabel(item.category)` in `.ro-cat`.
  - When `(item.tags ?? []).length > 0`, render a compact `<ul className="ro-tags" aria-label="Tags">` (or `<div className="ro-tags">`) with `<span className="ro-tag">` items for each tag.
- `components/lista/ShoppingList.js` and `components/client-shopping/ClientShoppingList.js`:
  - Replace `useCategoryFilter` with `useListFilters(rooms)`.
  - Render `<Select id="group-filter" label="Grupo" placeholder="Todos os grupos" ... />`, `<Select id="category-filter" label="Categoria" placeholder="Todas as categorias" ... />`, and `{filters.tags.length > 0 && <Select id="tag-filter" label="Tag" placeholder="Todas as tags" ... />}` in `.listbar`.
  - Show `'Nenhum item encontrado com esses filtros.'` when `filters.hasActiveFilter` is true and no items match.
- `app/styles/lista.css`: add `.ro-tags` and `.ro-tag` styles under a `/* novo */` comment using only existing CSS variables (`--chip`, `--line`, `--sage`, `--muted`).

- [ ] **Step 4: Run focused and full UI checks**

Run from `ui/nextjs/`:
1. `npx vitest run lib/category-filter.test.js components/lista/ components/client-shopping/`
2. `npm run lint` (0 errors, only the two known `@next/next/no-img-element` warnings)
3. `npm test` (all tests pass)
4. `npm run build` (production build passes)

- [ ] **Step 5: Commit**

```bash
git add ui/nextjs/lib/category-filter.js ui/nextjs/lib/category-filter.test.js \
  ui/nextjs/components/lista/ \
  ui/nextjs/components/client-shopping/ \
  ui/nextjs/app/styles/lista.css
git commit -m "Add group, category and tag filters and item badges to lists."
```
