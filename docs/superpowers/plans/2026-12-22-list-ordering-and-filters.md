# Category, Tag and Room Product Ordering + List Filter Reset Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Persist custom display ordering for categories and tags (and rename "Tintas e texturas" to "Pinturas e texturas"), automatically order room products by group and category across admin/client lists, and reset the category filter whenever the group filter changes.

**Architecture:** Flyway migration `V15` renames `"Tintas e texturas"` to `"Pinturas e texturas"` and adds an immutable `display_order` column (defaults `1..N`, custom `500`, `Outros` `1000`) to `product_categories` and `product_tags`. The API centralizes all sorting (office catalogs, product tag refs, and `Room.orderedProducts()` used by `RoomResponse` and `ClientListDetailResponse`) and exposes additive `displayOrder` on `ProductCategoryRef` and `ProductTagRef`. The Next.js UI reads `displayOrder` in `lib/category-filter.js` to sort filter dropdowns consistently and clears the selected category on any group filter change.

**Tech Stack:** Java 25, Spring Boot 4.1, PostgreSQL 18, Flyway, JUnit 5 + MockMvcTester + Testcontainers; Next.js 15, React 19, plain JS, Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-22-list-ordering-and-filters-design.md`

## Global Constraints

- Work inside the existing worktree `.worktrees/category-groups-and-tags` on branch `feat/category-groups-and-tags`.
- Never edit `V14__add_category_groups_and_product_tags.sql` or any earlier migration; all schema changes go in `V15__order_categories_tags_and_rename_pinturas.sql`.
- Keep `ProductCategoryResponse` and `ProductTagResponse` JSON shapes unchanged; add `int displayOrder` only to `ProductCategoryRef` and `ProductTagRef`.
- Exact default orders:
  - **Civil (`1..13`, `Outros = 1000`):** 1 Hidráulica, 2 Elétrica, 3 Climatização, 4 Pisos, revestimentos e rodapés, 5 Esquadrias, 6 Forros, 7 Pedras, 8 Louças e metais, 9 Pinturas e texturas, 10 Vidros e espelhos, 11 Luminotécnica, 12 Acústica, 13 Acessibilidade, 1000 Outros.
  - **Ambientação (`1..7`, `Outros = 1000`):** 1 Marcenaria, 2 Eletrodomésticos, 3 Equipamentos, 4 Iluminação decorativa, 5 Mobiliário solto, 6 Têxteis, 7 Adornos, 1000 Outros.
  - **Tags (`1..4`):** 1 Material, 2 Insumo, 3 Frete, 4 Mão de obra.
  - Custom categories and custom tags default to `displayOrder = 500` and tie-break alphabetically in pt-BR (`Collator.PRIMARY` on API, `localeCompare('pt-BR', { sensitivity: 'base' })` on UI).
- Commit messages are one short imperative sentence ending with a period. User-facing text is Brazilian Portuguese; code/tests/comments are English.
- Per repo and user rules, every task is reviewed by `code-quality-reviewer` before advancing, and before finishing run `./mvnw verify` in `api/` and `npm run lint && npm test` in `ui/nextjs/`.

## Review Focus

1. **Office already created `"Pinturas e texturas"` manually in `CIVIL` before `V15` runs:** `V15` must not fail `uk_product_categories_office_group_key`, must keep existing rows intact, and must assign `display_order = 9` to `'pinturas e texturas'` -> pinned in Task 1 (`ProductCategoryMigrationTest`).
2. **Renaming or deleting+restoring a default category or tag:** must preserve its original `display_order` so a renamed/restored default never jumps into the custom `500` block -> pinned in Task 1 (`ProductCategoryControllerTest`, `ProductTagControllerTest`).
3. **Deleted category still attached to a product in a room:** room product ordering must still sort it by `(group, displayOrder, name)` without dropping it or failing, while list filters keep hiding deleted categories -> pinned in Task 2 (`ShoppingListControllerTest`).
4. **Multiple products in the same category and editing a product's category:** products in the same category preserve insertion order (`createdAt, id`), and changing a product's category moves it to its new group/category slot in both admin and client list responses -> pinned in Task 2 (`ShoppingListControllerTest`, `ClientShoppingListControllerTest`).
5. **Resetting Grupo to `"Todos os grupos"` while Categoria, Tag, Status, and print selection are active:** clears Categoria to `''` and widens visible items while keeping Tag, Status, and print selection untouched -> pinned in Task 3 (`category-filter.test.js`, `ShoppingList.test.js`, `ClientShoppingList.test.js`).

---

### Task 1: Flyway `V15` migration, entity `displayOrder`, and office catalog ordering

**Files:**
- Create: `api/src/main/resources/db/migration/V15__order_categories_tags_and_rename_pinturas.sql`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/ProductCategory.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/ProductTag.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/repository/ProductCategoryRepository.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductCategoryService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/repository/ProductTagRepository.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductTagService.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/repository/ProductCategoryMigrationTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ProductCategoryControllerTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java`

**Interfaces:**
- Consumes: `CategoryGroup` enum (`CIVIL`, `AMBIENTACAO`), `ProductCategory.keyOf(String)`, `ProductCategoryResponse(UUID id, CategoryGroup group, String name, long productCount)`, `ProductTagResponse(UUID id, String name, long productCount)`.
- Produces:
  - `ProductCategory.CUSTOM_DISPLAY_ORDER = 500`, `ProductCategory.OUTROS_DISPLAY_ORDER = 1000`, `int ProductCategory.getDisplayOrder()`, `static Comparator<ProductCategory> ProductCategory.displayComparator()`.
  - `ProductTag.CUSTOM_DISPLAY_ORDER = 500`, `int ProductTag.getDisplayOrder()`, `static Comparator<ProductTag> ProductTag.displayComparator()`.
  - `ProductCategoryRepository.OrderedSummary(UUID id, CategoryGroup group, String name, int displayOrder, long productCount)` and `findActiveOrderedSummaries(UUID officeId)`.
  - `ProductTagRepository.OrderedSummary(UUID id, String name, int displayOrder, long productCount)` and `findActiveOrderedSummaries(UUID officeId)`.
  - DB columns `product_categories.display_order integer not null default 500` and `product_tags.display_order integer not null default 500`.

- [ ] **Step 1: Update and add failing tests for V15 migration, category ordering, and tag ordering**

In `ProductCategoryMigrationTest.java`:
- Update `CIVIL_NAMES` to replace `"Tintas e texturas"` with `"Pinturas e texturas"` and keep `V14_CIVIL_NAMES` for the existing V13->V14 test (since `migratingFromV13ClassifiesExistingAndCustomCategoriesSafely` targets `"14"`).
- In `newOfficeGetsTwentyTwoGroupedCategoriesAndFourDefaultTags`, also assert the seeded `display_order` order: querying `order by display_order, name` returns the exact 14 Civil names, exact 8 Ambientação names, and exact 4 Tag names (`Material`, `Insumo`, `Frete`, `Mão de obra`).
- Add `migratingFromV14RenamesPinturasAssignsDisplayOrderAndHandlesConflict`:
  - Migrate an isolated schema `migration_v15_check` to target `"14"`.
  - Seed `office1` (standard V14 office plus custom Civil category `"Paisagismo"` and custom tag `"Urgente"`) and `office2` (which manually already has a Civil category `"Pinturas e texturas"` alongside `"Tintas e texturas"`).
  - Run Flyway migrate to `"15"`.
  - Assert for `office1`: Civil ordered by `display_order, name` equals `Hidráulica, Elétrica, Climatização, Pisos, revestimentos e rodapés, Esquadrias, Forros, Pedras, Louças e metais, Pinturas e texturas, Vidros e espelhos, Luminotécnica, Acústica, Acessibilidade, Paisagismo, Outros` (with `Paisagismo` at `500` and `Outros` at `1000`); Ambientação ordered by `display_order, name` equals `Marcenaria, Eletrodomésticos, Equipamentos, Iluminação decorativa, Mobiliário solto, Têxteis, Adornos, Outros`; Tags ordered by `display_order, name` equals `Material, Insumo, Frete, Mão de obra, Urgente` (with `Urgente` at `500`).
  - Assert for `office2`: migration succeeds without conflict, `"Pinturas e texturas"` has `display_order = 9`, and `"Tintas e texturas"` remains untouched.

In `ProductCategoryControllerTest.java`:
- Update `listsActiveCategoriesOrderedByGroupThenPortugueseAlphabeticalOrder` (rename to `listsActiveCategoriesInDisplayOrderByGroup`) to assert the exact 14 Civil names followed by the exact 8 Ambientação names.
- Add test `customCategoriesAppearAlphabeticallyBeforeOutrosAndRenamedOrRestoredDefaultsKeepPosition`:
  - Create custom Civil categories `"Zeladoria"` and `"Alvenaria"` -> appear after `"Acessibilidade"` in order `"Alvenaria"`, `"Zeladoria"`, `"Outros"`.
  - Rename `"Hidráulica"` to `"Z-Hidráulica"` -> stays first in Civil.
  - Delete and recreate `"Elétrica"` -> stays second in Civil (right after `"Z-Hidráulica"`).

In `ProductTagControllerTest.java`:
- Update `listsActiveTagsInPortugueseAlphabeticalOrder` (rename to `listsActiveTagsInDisplayOrder`) to assert `containsExactly(MATERIAL, INSUMO, FRETE, MAO_DE_OBRA)`.
- Update `createsTagAndListsIt` to assert `containsExactly(MATERIAL, INSUMO, FRETE, MAO_DE_OBRA, MONTAGEM)`.
- Add test `customTagsAppearAlphabeticallyAfterDefaultsAndRenamedOrRestoredDefaultsKeepPosition`:
  - Create `"Urgente"` and `"Aluguel"` -> list order is `Material, Insumo, Frete, Mão de obra, Aluguel, Urgente`.
  - Rename `"Material"` to `"Z-Material"` -> stays first.
  - Delete and recreate `"Frete"` as `"frete"` -> stays at index 2 (between `"Insumo"` and `"Mão de obra"`).

- [ ] **Step 2: Run targeted tests to verify they fail**

Run from `.worktrees/category-groups-and-tags/api`:
```bash
./mvnw test -Dtest='ProductCategoryMigrationTest,ProductCategoryControllerTest,ProductTagControllerTest'
```
Expected: FAIL on the new ordering and V15 assertions (not compile errors).

- [ ] **Step 3: Create `V15__order_categories_tags_and_rename_pinturas.sql`**

Create `api/src/main/resources/db/migration/V15__order_categories_tags_and_rename_pinturas.sql`:
1. Conflict-safe rename of `'tintas e texturas'` -> `'Pinturas e texturas'` (`name_key = 'pinturas e texturas'`) in `CIVIL` using `where ... and not exists (...)`.
2. `alter table product_categories add column display_order integer not null default 500;`
3. `alter table product_tags add column display_order integer not null default 500;`
4. Update `product_categories.display_order` for all 22 defaults by `(category_group, name_key)` matching the Global Constraints table (`1..13` + `1000` for Civil; `1..7` + `1000` for Ambientação).
5. Update `product_tags.display_order` for all 4 defaults by `name_key` (`material=1`, `insumo=2`, `frete=3`, `mao de obra=4`).
6. `create or replace function seed_product_categories(p_office uuid)` inserting `(id, office_id, category_group, name, name_key, display_order, created_at, updated_at)` with `"Pinturas e texturas"` and all 22 `display_order` values.
7. `create or replace function seed_product_tags(p_office uuid)` inserting `(id, office_id, name, name_key, display_order, created_at, updated_at)` with all 4 `display_order` values.

- [ ] **Step 4: Add `displayOrder` and comparators to `ProductCategory` and `ProductTag`, and update repositories/services**

In `ProductCategory.java`:
- Add `public static final int CUSTOM_DISPLAY_ORDER = 500;` and `public static final int OUTROS_DISPLAY_ORDER = 1000;`.
- Add `private int displayOrder = CUSTOM_DISPLAY_ORDER;` (column maps to `display_order` via Spring naming strategy) and `public int getDisplayOrder()`.
- Add `public static Comparator<ProductCategory> displayComparator()` using pt-BR `Collator.PRIMARY`: `Comparator.comparing(ProductCategory::getGroup).thenComparingInt(ProductCategory::getDisplayOrder).thenComparing(ProductCategory::getName, collator)`.

In `ProductTag.java`:
- Add `public static final int CUSTOM_DISPLAY_ORDER = 500;`.
- Add `private int displayOrder = CUSTOM_DISPLAY_ORDER;` and `public int getDisplayOrder()`.
- Add `public static Comparator<ProductTag> displayComparator()` using pt-BR `Collator.PRIMARY`: `Comparator.comparingInt(ProductTag::getDisplayOrder).thenComparing(ProductTag::getName, collator)`.

In `ProductCategoryRepository.java` and `ProductCategoryService.java`:
- Add nested record `OrderedSummary(UUID id, CategoryGroup group, String name, int displayOrder, long productCount)` and query `findActiveOrderedSummaries(UUID officeId)` selecting `c.displayOrder` (including it in `group by`).
- In `ProductCategoryService.list(UUID officeId)`, sort `OrderedSummary` by `group`, `displayOrder`, `name` (`Collator.PRIMARY` pt-BR) and map to `ProductCategoryResponse`.

In `ProductTagRepository.java` and `ProductTagService.java`:
- Add nested record `OrderedSummary(UUID id, String name, int displayOrder, long productCount)` and query `findActiveOrderedSummaries(UUID officeId)` selecting `t.displayOrder`.
- In `ProductTagService.list(UUID officeId)`, sort `OrderedSummary` by `displayOrder`, `name` (`Collator.PRIMARY` pt-BR) and map to `ProductTagResponse`.

- [ ] **Step 5: Run targeted tests to verify they pass**

Run from `.worktrees/category-groups-and-tags/api`:
```bash
./mvnw test -Dtest='ProductCategoryMigrationTest,ProductCategoryControllerTest,ProductTagControllerTest,ProductCategoryTest'
```
Expected: PASS (0 failures, 0 errors).

- [ ] **Step 6: Commit**

```bash
git -C .worktrees/category-groups-and-tags add api/src/main/resources/db/migration/V15__order_categories_tags_and_rename_pinturas.sql api/src/main/java/br/com/fluiar/selecao/model/ProductCategory.java api/src/main/java/br/com/fluiar/selecao/model/ProductTag.java api/src/main/java/br/com/fluiar/selecao/repository/ProductCategoryRepository.java api/src/main/java/br/com/fluiar/selecao/service/ProductCategoryService.java api/src/main/java/br/com/fluiar/selecao/repository/ProductTagRepository.java api/src/main/java/br/com/fluiar/selecao/service/ProductTagService.java api/src/test/java/br/com/fluiar/selecao/repository/ProductCategoryMigrationTest.java api/src/test/java/br/com/fluiar/selecao/controller/ProductCategoryControllerTest.java api/src/test/java/br/com/fluiar/selecao/controller/ProductTagControllerTest.java
git -C .worktrees/category-groups-and-tags commit -m "Add V15 display order for categories and tags and rename Pinturas e texturas."
```

---

### Task 2: `displayOrder` on category/tag refs, product tag ordering, and room product ordering

**Files:**
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Room.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRef.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRef.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/RoomResponse.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ClientListDetailResponse.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ShoppingListControllerTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java`

**Interfaces:**
- Consumes: `ProductCategory.getDisplayOrder()`, `ProductCategory.displayComparator()`, `ProductTag.getDisplayOrder()`, `ProductTag.displayComparator()`.
- Produces:
  - `List<Product> Room.orderedProducts()` — returns `products` stably sorted by `Comparator.comparing(Product::getCategory, ProductCategory.displayComparator())`, preserving `@OrderBy("createdAt, id")` within the same category.
  - `ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted, int displayOrder)`.
  - `ProductTagRef(UUID id, String name, boolean deleted, int displayOrder)` with `sortedOf(Collection<ProductTag>)` sorted by `ProductTag.displayComparator()`.

- [ ] **Step 1: Update and add failing tests for tag ref ordering, `displayOrder` fields, and room product ordering**

In `ProductControllerTest.java`:
- Update `createsProductWithMultipleTagsSortedInPortugueseAndDeduplicated` (rename to `createsProductWithMultipleTagsInDisplayOrderAndDeduplicated`):
  - Assert `$.tags[*].name` is `containsExactly(MATERIAL, FRETE, MAO_DE_OBRA)` and `$.tags[*].displayOrder` is `containsExactly(1, 3, 4)`, and `$.category.displayOrder` is `1000`.
- In `responseIncludesCategory`, assert `$.category.displayOrder` is `7` (`Pedras`).

In `ShoppingListControllerTest.java`:
- Add `getListOrdersRoomProductsByGroupCategoryDisplayOrderAndCreationOrder`:
  - In a single room, create products in scrambled order:
    1. `"Armário"` (Ambientação · Marcenaria)
    2. `"Tomada 1"` (Civil · Elétrica)
    3. `"Pia"` (Civil · Hidráulica)
    4. `"Sofá"` (Ambientação · Mobiliário solto)
    5. `"Tomada 2"` (Civil · Elétrica)
    6. `"Item Extra"` (Civil · Outros)
    7. `"Item Custom"` (Civil · custom category `"Alvenaria"` created via API)
    8. `"Item Removido"` (Civil · `"Forros"`, then soft-delete `"Forros"`)
  - Assert `GET /api/lists/{id}` returns `$.rooms[0].products[*].name` in exact order:
    `["Pia", "Tomada 1", "Tomada 2", "Item Removido", "Item Custom", "Item Extra", "Armário", "Sofá"]`.
  - Update `"Armário"`'s category via `PUT /api/products/{id}` to Civil · Hidráulica, then re-fetch `GET /api/lists/{id}` and assert `"Armário"` now appears right after `"Pia"` (both Hidráulica, preserving creation order between them, before `"Tomada 1"`).

In `ClientShoppingListControllerTest.java`:
- Update `clientListIncludesCategory` to assert `$.rooms[0].products[0].category.displayOrder` is `1000`.
- Update `clientListIncludesSortedTagsWithDeletedFlag` to assert `$.rooms[0].products[0].tags[*].name` is `containsExactly("Material", "Frete", "Mão de obra")`, `deleted` is `containsExactly(false, true, false)`, and `displayOrder` is `containsExactly(1, 3, 4)`.
- Add `clientListOrdersRoomProductsByGroupCategoryAndCreationOrder`:
  - Add Marcenaria, Elétrica 1, Hidráulica, Elétrica 2 into the room (plus existing Chair in Ambientação · Outros).
  - Assert `GET /api/client/lists/{id}` returns `$.rooms[0].products[*].name` in order: Hidráulica, Elétrica 1, Elétrica 2, Marcenaria, Chair.

- [ ] **Step 2: Run targeted tests to verify they fail**

Run from `.worktrees/category-groups-and-tags/api`:
```bash
./mvnw test -Dtest='ProductControllerTest,ShoppingListControllerTest,ClientShoppingListControllerTest'
```
Expected: FAIL on tag order, `displayOrder`, and room product order assertions.

- [ ] **Step 3: Implement `Room.orderedProducts()`, `ProductCategoryRef`, `ProductTagRef`, `RoomResponse`, and `ClientListDetailResponse`**

- In `Room.java`: add `public List<Product> orderedProducts()` returning `products.stream().sorted(Comparator.comparing(Product::getCategory, ProductCategory.displayComparator())).toList()`. (Because `products` is loaded with `@OrderBy("createdAt, id")` and `Stream.sorted` uses TimSort, items in the same category keep their `(createdAt, id)` creation order.)
- In `ProductCategoryRef.java`: add `int displayOrder` component and populate `category.getDisplayOrder()` in `of(ProductCategory)`.
- In `ProductTagRef.java`: add `int displayOrder` component, populate `tag.getDisplayOrder()` in `of(ProductTag)`, and sort `sortedOf(Collection<ProductTag>)` using `ProductTag.displayComparator()` before mapping to `ProductTagRef::of`.
- In `RoomResponse.java`: use `room.orderedProducts().stream().map(ProductResponse::of).toList()`.
- In `ClientListDetailResponse.java`: use `room.orderedProducts().stream().map(ClientProduct::of).toList()`.

- [ ] **Step 4: Run full API verification**

Run from `.worktrees/category-groups-and-tags/api`:
```bash
./mvnw verify
```
Expected: `BUILD SUCCESS` with 0 failures, 0 errors, 0 skipped.

- [ ] **Step 5: Commit**

```bash
git -C .worktrees/category-groups-and-tags add api/src/main/java/br/com/fluiar/selecao/model/Room.java api/src/main/java/br/com/fluiar/selecao/dto/ProductCategoryRef.java api/src/main/java/br/com/fluiar/selecao/dto/ProductTagRef.java api/src/main/java/br/com/fluiar/selecao/dto/RoomResponse.java api/src/main/java/br/com/fluiar/selecao/dto/ClientListDetailResponse.java api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java api/src/test/java/br/com/fluiar/selecao/controller/ShoppingListControllerTest.java api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java
git -C .worktrees/category-groups-and-tags commit -m "Order room products by group and category and expose displayOrder on refs."
```

---

### Task 3: UI filter reset on group change and `displayOrder` filter sorting

**Files:**
- Modify: `ui/nextjs/lib/category-filter.js`
- Modify: `ui/nextjs/test-support/fixtures.js`
- Test: `ui/nextjs/lib/category-filter.test.js`
- Test: `ui/nextjs/components/lista/ShoppingList.test.js`
- Test: `ui/nextjs/components/client-shopping/ClientShoppingList.test.js`

**Interfaces:**
- Consumes: `product.category.displayOrder` (number, defaults to `500` when omitted) and `tag.displayOrder` (number, defaults to `500` when omitted) from API DTOs.
- Produces:
  - `categoryOptions(rooms, group = '')` sorted by `(groupOrder, displayOrder, name pt-BR)`, preserving cross-group name collision suffixes when `group === ''`.
  - `tagOptions(rooms)` sorted by `(displayOrder, label pt-BR)`.
  - `useListFilters(rooms)` where `setGroup(nextGroup)` always clears `categoryId` to `''` (including when `nextGroup === ''`), while keeping `tagId` untouched.

- [ ] **Step 1: Update fixtures and add/update failing UI tests**

In `ui/nextjs/test-support/fixtures.js`:
- Add `displayOrder: 2` to `PRODUCT.category` (`Eletrodomésticos`).
- Put `TAGS` in display order (`Material` before `Frete`) and `CATEGORIES` in display order (`CIVIL` `Luminotécnica` before `AMBIENTACAO` `Eletrodomésticos`) if no unrelated test breaks — check `TagManager.test.js` / `CategoryManager.test.js` / `ProductForm.test.js` if they import `CATEGORIES` or `TAGS`.

In `ui/nextjs/lib/category-filter.test.js`:
- Update `cat(id, group, name, deleted = false, displayOrder = 500)` and `tag(id, name, deleted = false, displayOrder = 500)`.
- Update `categoryOptions` tests to verify sorting by `(groupOrder, displayOrder, name pt-BR)`:
  - Civil categories appear before Ambientação categories when `group === ''`, ordered by `displayOrder` (e.g., `Hidráulica (1)`, `Elétrica (2)`, `Alvenaria (500)`, `Zeladoria (500)`, `Outros (Civil) (1000)`, then `Marcenaria (1)`, `Outros (Ambientação) (1000)`).
  - Cross-group collision test still disambiguates `Outros (Civil)` and `Outros (Ambientação)` with Civil first.
- Update `tagOptions` test to verify sorting by `displayOrder` then pt-BR name (`Material (1)`, `Insumo (2)`, `Frete (3)`, `Mão de obra (4)`, `Aluguel (500)`, `Urgente (500)`).

In `ui/nextjs/components/lista/ShoppingList.test.js`:
- Add `displayOrder` to local fixtures (`LUZ: 11`, `MATERIAL: 1`, `FRETE: 3`, `ANTIGA: 500`).
- Update expected category filter labels to `['Todas as categorias', 'Luminotécnica', 'Eletrodomésticos']` (Civil before Ambientação) and tag filter labels to `['Todas as tags', 'Material', 'Frete']`.
- Add test `choosing all groups clears the selected category while keeping tag, status and print selection`:
  - Render `tagged()`, check print box for `'Capacho'`, click `'Comprados'` status, pick `Tag = MATERIAL`, pick `Grupo = CIVIL`, pick `Categoria = LUZ`.
  - Change `Grupo` back to `''` (`"Todos os grupos"`).
  - Assert `Categoria` value is `''`, `Tag` value is still `MATERIAL.id`, `'Comprados'` is still `aria-pressed="true"`, `'Varal'` is visible, and print selection still has `'Capacho'`.

In `ui/nextjs/components/client-shopping/ClientShoppingList.test.js`:
- Add `displayOrder` to local `LUZ`, `FRETE`, `ANTIGA` and add a test (or extend the group/category filter test) verifying that selecting `Grupo = CIVIL` + `Categoria = LUZ`, then switching `Grupo` to `''` (`"Todos os grupos"`), resets `Categoria` to `''` and shows items from both groups again while keeping the selected `Tag`.

- [ ] **Step 2: Run targeted UI tests to verify they fail**

Run from `.worktrees/category-groups-and-tags/ui/nextjs`:
```bash
npx vitest run lib/category-filter.test.js components/lista/ShoppingList.test.js components/client-shopping/ClientShoppingList.test.js
```
Expected: FAIL on category order, tag order, and resetting category when selecting `"Todos os grupos"`.

- [ ] **Step 3: Update `ui/nextjs/lib/category-filter.js`**

- Add `const DEFAULT_DISPLAY_ORDER = 500;` and `const orderOf = (item) => item.displayOrder ?? DEFAULT_DISPLAY_ORDER;`.
- Update `compareCategories`:
  `((GROUP_ORDER.get(a.group) ?? GROUP_ORDER.size) - (GROUP_ORDER.get(b.group) ?? GROUP_ORDER.size)) || (orderOf(a) - orderOf(b)) || comparePtBr(a.name, b.name)`.
- In `categoryOptions(rooms, group = '')`: retain `displayOrder` on each entry in `byId` before sorting with `compareCategories`.
- In `tagOptions(rooms)`: retain `displayOrder` on each entry in `byId`, sort by `(orderOf(a) - orderOf(b)) || comparePtBr(a.label, b.label)`, and return `{ value, label }`.
- In `useListFilters(rooms)`: simplify `setGroup` to:
  ```js
  const setGroup = (nextGroup) => {
    setSelectedGroup(nextGroup);
    setSelectedCategory('');
  };
  ```

- [ ] **Step 4: Run UI lint and full test suite**

Run from `.worktrees/category-groups-and-tags/ui/nextjs`:
```bash
npx vitest run lib/category-filter.test.js components/lista/ShoppingList.test.js components/client-shopping/ClientShoppingList.test.js && npm run lint && npm test
```
Expected: all tests pass; `npm run lint` reports 0 errors (only the two known `@next/next/no-img-element` warnings).

- [ ] **Step 5: Commit**

```bash
git -C .worktrees/category-groups-and-tags add ui/nextjs/lib/category-filter.js ui/nextjs/lib/category-filter.test.js ui/nextjs/test-support/fixtures.js ui/nextjs/components/lista/ShoppingList.test.js ui/nextjs/components/client-shopping/ClientShoppingList.test.js
git -C .worktrees/category-groups-and-tags commit -m "Sort list filter options by displayOrder and clear category on group change."
```
