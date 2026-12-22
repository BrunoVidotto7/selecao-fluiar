# Domain Event Logs and Verba Product Unit Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add structured `log.info` domain event logs across core client and admin API services and add the `"Verba"` (`LUMP_SUM`) product unit across PostgreSQL, the Spring Boot API, and the Next.js UI.

**Architecture:** Each of the 7 API services emits single-line `key=value` `log.info` events after validation, locking, and persistence succeed, carrying only UUIDs, enums, roles, and boolean/count flags (zero PII/secrets). The `"Verba"` unit extends `ProductUnit` with `LUMP_SUM` (integer `1..999`, matching `UNIT`), relaxes `products_unit_check` in Flyway `V16` while reusing `products_quantity_unit_check`, and centralizes unit options, short labels (`vb.`), and validation in `ui/nextjs/lib/quantity.js`.

**Tech Stack:** Java 25, Spring Boot 4.1.2, PostgreSQL 18, Flyway, JUnit 5 + MockMvcTester + OutputCaptureExtension + Testcontainers; Next.js 15, React 19, JavaScript, Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-22-domain-event-logs-design.md`

## Global Constraints

- Work inside `.worktrees/domain-event-logs` on branch `feat/domain-event-logs` (rebased on `main`).
- User-facing copy is Brazilian Portuguese; code identifiers, API endpoints, JSON fields, comments, and test names are English.
- Never log PII or secrets: no names, emails, phones, CPFs, client note text, product names/notes/links, or `shareToken` values.
- Never edit existing Flyway migrations (`V1`–`V15`); schema changes go in `V16__add_lump_sum_product_unit.sql`.
- API commands run from `api/` with `./mvnw` and JDK 25 (`export JAVA_HOME=$(/usr/libexec/java_home -v 25)` if needed). UI commands run from `ui/nextjs/` with `npm` / `npx vitest run`.
- Commit messages are one short imperative English sentence ending with a period.
- Mandatory verification before completion: API `./mvnw verify` (0 failures/errors/skipped); UI `npm run lint` (0 errors, only the two known `@next/next/no-img-element` warnings), `npm test`, and `npm run build` (if routes/layouts/config changed); plus mandatory `code-quality-reviewer` independent review.

## Review Focus

1. **Combined `PATCH /api/products/{id}` with `bought` and invalid `quantity` (e.g. decimal on `LUMP_SUM`)**: must return `400` and emit neither `product.purchase` nor `product result=quantity_updated`; when both are valid, must emit both lines with accurate `changed=<bool>`. (Pinned in Task 3.)
2. **Switching `ProductForm` directly from `SQUARE_METER` (`12,5`) to `LUMP_SUM`**: must immediately display `QUANTITY_UNIT_INVALID`, block submission, render the integer stepper, and pressing `Aumentar` must produce `'13'`. (Pinned in Task 4.)
3. **Inline quantity edit on a `LUMP_SUM` row in `RoomTable`**: typing a decimal (`1,5`) must show `QUANTITY_UNIT_INVALID` without calling `onQty`; typing a valid integer (`3`) must commit via `onQty(id, 3)`. (Pinned in Task 4.)
4. **Zero PII or secret leakage across all new log lines**: client name/email/phone/CPF, list name, product name/notes, client note text, and `shareToken` (on both `resolve` and `rotateShareToken`) must never appear in captured output. (Pinned in Tasks 2 and 3.)
5. **`READER` vs `EDITOR` authorization boundaries on client logs**: `READER` calling `POST /api/client/lists/{listId}/activity` succeeds (`204`) and logs `list.opened actor=client`, while `READER` calling `setPurchase` or `setClientNotes` fails (`403`) and emits no success log. (Pinned in Task 2.)

---

### Task 1: API — `LUMP_SUM` Product Unit and Flyway `V16` Migration

**Files:**
- Create: `api/src/main/resources/db/migration/V16__add_lump_sum_product_unit.sql`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/ProductUnit.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java`

**Interfaces:**
- Consumes: `ErrorMessages.QUANTITY_UNIT_INVALID`, existing `products_quantity_check` and `products_quantity_unit_check` from `V11`.
- Produces: `ProductUnit.LUMP_SUM` (JSON `"LUMP_SUM"`, accepts integer `1..999` with `QUANTITY_UNIT_INVALID` error message across `POST /api/lists/{listId}/products`, `PUT /api/products/{id}`, `PATCH /api/products/{id}`, and serialized in `ProductResponse` and `ClientListDetailResponse`).

- [ ] **Step 1: Write failing integration tests for `LUMP_SUM` in `ProductControllerTest` and `ClientShoppingListControllerTest`**

In `ProductControllerTest.java`, add tests:
- `createsAndUpdatesLumpSumProductWithIntegerQuantity`: `POST` with `withUnit(mixer(kitchenId), 2, "LUMP_SUM")` and `unitPrice: 1500.00` returns `201` with `$.unit == "LUMP_SUM"`, raw JSON quantity `"2"`, and `GET /api/lists/{listId}` reports `stats.estimatedTotal == 3000.00`; then `PUT /api/products/{id}` switching to `unit: "UNIT"` and back to `unit: "LUMP_SUM"` with `quantity: 1` returns `200` with `$.unit == "LUMP_SUM"`.
- `rejectsInvalidQuantitiesForLumpSumProduct`: `POST` with `quantity` in `List.of(0, 1000, 1.5)` and `unit: "LUMP_SUM"` returns `400` with `$.errors.quantity == QUANTITY_UNIT_INVALID`.
- `statusPatchAppliesLumpSumUnit`: creates a `LUMP_SUM` product with `quantity: 1`; `PATCH` with `{"quantity": 1.5}` returns `400` with `$.errors.quantity == QUANTITY_UNIT_INVALID`; `PATCH` with `{"quantity": 3}` returns `200` with `$.quantity == 3`.

In `ClientShoppingListControllerTest.java`, add test:
- `clientListIncludesLumpSumUnit`: creates a product with `unit: "LUMP_SUM"` and `quantity: 2` on the client's list, calls `GET /api/client/lists/{listId}`, asserts `200` and `$.rooms[0].products[0].unit == "LUMP_SUM"` and `$.rooms[0].products[0].quantity == 2`.

- [ ] **Step 2: Run the tests to verify they fail**

Run (from `api/`):
`./mvnw test -Dtest='ProductControllerTest#createsAndUpdatesLumpSumProductWithIntegerQuantity+rejectsInvalidQuantitiesForLumpSumProduct+statusPatchAppliesLumpSumUnit,ClientShoppingListControllerTest#clientListIncludesLumpSumUnit'`
Expected: FAIL (`400` enum deserialization failure for `"LUMP_SUM"`).

- [ ] **Step 3: Create `V16__add_lump_sum_product_unit.sql` and add `LUMP_SUM` to `ProductUnit`**

Create `api/src/main/resources/db/migration/V16__add_lump_sum_product_unit.sql`:
```sql
alter table products drop constraint products_unit_check;
alter table products add constraint products_unit_check check (unit in ('UNIT', 'SQUARE_METER', 'LUMP_SUM'));
```
(`V11`'s `products_quantity_check` and `products_quantity_unit_check` already enforce integers `1..999` for any unit other than `SQUARE_METER`.)

In `api/src/main/java/br/com/fluiar/selecao/model/ProductUnit.java`, add after `SQUARE_METER`:
`LUMP_SUM("1", "999", 0, ErrorMessages.QUANTITY_UNIT_INVALID)`

- [ ] **Step 4: Run the affected test classes to verify they pass**

Run (from `api/`):
`./mvnw test -Dtest='ProductControllerTest,ClientShoppingListControllerTest'`
Expected: PASS (0 failures, 0 errors).

- [ ] **Step 5: Commit**

```bash
git add api/src/main/resources/db/migration/V16__add_lump_sum_product_unit.sql \
  api/src/main/java/br/com/fluiar/selecao/model/ProductUnit.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ProductControllerTest.java \
  api/src/test/java/br/com/fluiar/selecao/controller/ClientShoppingListControllerTest.java
git commit -m "Add the LUMP_SUM product unit and V16 migration."
```

---

### Task 2: API — Client and Share-Link Domain Event Logs

**Files:**
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ClientShoppingListService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ListAccessService.java`
- Test: Create `api/src/test/java/br/com/fluiar/selecao/config/ClientDomainEventLoggingTest.java`

**Interfaces:**
- Consumes: `ApiIntegrationTest` helpers, `OutputCaptureExtension`, `CapturedOutput`.
- Produces: SLF4J `log.info` lines:
  - `list.opened actor=client officeId={} listId={} clientId={}` (in `ClientShoppingListService.recordActivity`)
  - `list.share_link result=opened officeId={} listId={} userId={} role={}` (in `ListAccessService.resolve`)
  - `product.purchase actor=client officeId={} listId={} productId={} clientId={} bought={} changed={}` (in `ClientShoppingListService.setPurchase`)
  - `product.client_note actor=client officeId={} listId={} productId={} clientId={} cleared={} changed={}` (in `ClientShoppingListService.setClientNotes`)

- [ ] **Step 1: Write failing integration tests in `ClientDomainEventLoggingTest.java`**

Create `api/src/test/java/br/com/fluiar/selecao/config/ClientDomainEventLoggingTest.java` extending `ApiIntegrationTest`, with `@ExtendWith(OutputCaptureExtension.class)` on test methods taking `CapturedOutput output`:
- `clientActionsEmitStructuredLogsWithoutPiiOrSecrets`:
  - Admin creates client (`"Marina Sensível"`, `"marina.log@fluiar.com.br"`), invites client, creates list, room, and product; fetches `shareToken` from `GET /api/lists/{listId}`.
  - Client calls `POST /api/client/lists/{listId}/activity` (`204`) → asserts `output.getOut()` contains `list.opened actor=client officeId=<officeId> listId=<listId> clientId=<clientId>`.
  - Client calls `GET /api/public/lists/{shareToken}` (`200`) → asserts `list.share_link result=opened officeId=<officeId> listId=<listId> userId=<clientUserId> role=CLIENT` and `doesNotContain(shareToken)`.
  - Client calls `PATCH /api/client/lists/{listId}/products/{productId}` with `{"bought": true}` (`200`) → asserts `product.purchase actor=client officeId=<officeId> listId=<listId> productId=<productId> clientId=<clientId> bought=true changed=true`.
  - Client repeats `PATCH` with `{"bought": true}` (`200`) → asserts `bought=true changed=false`.
  - Client calls `PUT /api/client/lists/{listId}/products/{productId}/client-notes` with `{"clientNotes": "Nota secreta do cliente"}` (`200`) → asserts `product.client_note actor=client officeId=<officeId> listId=<listId> productId=<productId> clientId=<clientId> cleared=false changed=true`.
  - Client repeats same note (`200`) → asserts `cleared=false changed=false`.
  - Client clears note with `{"clientNotes": ""}` (`200`) → asserts `cleared=true changed=true`.
  - Asserts `output.getOut()` does NOT contain `"Marina Sensível"`, `"marina.log@fluiar.com.br"`, `"Nota secreta do cliente"`, or `shareToken`.
- `readerCanLogActivityOpenButForbiddenAndUnauthorizedRequestsEmitNoEventLogs`:
  - Adds a second client as `READER` on the list, plus a third client with no access.
  - `READER` calls `POST /api/client/lists/{listId}/activity` (`204`) → asserts `list.opened actor=client officeId=<officeId> listId=<listId> clientId=<readerClientId>`.
  - `READER` calls `PATCH` purchase (`403`) and `PUT` client notes (`403`), and unauthorized client calls `POST` activity (`404`) and `GET /api/public/lists/{shareToken}` (`404`) → asserts `output.getOut()` does NOT contain `product.purchase`, `product.client_note`, `list.share_link`, or `clientId=<unauthorizedClientId>`.

- [ ] **Step 2: Run the new test class to verify it fails**

Run (from `api/`):
`./mvnw test -Dtest=ClientDomainEventLoggingTest`
Expected: FAIL on assertions expecting `list.opened actor=client ...`.

- [ ] **Step 3: Add `log.info` calls to `ClientShoppingListService` and `ListAccessService`**

In `ClientShoppingListService.java`:
- Add `private static final Logger log = LoggerFactory.getLogger(ClientShoppingListService.class);`.
- In `setPurchase`: capture `boolean changed = product.isBought() != request.bought();` before mutating `product`, then after `activity.recordHumanChange(list);` log:
  `log.info("product.purchase actor=client officeId={} listId={} productId={} clientId={} bought={} changed={}", officeId, listId, productId, clientId, request.bought(), changed);`
- In `setClientNotes`: capture `boolean changed = !Objects.equals(current, request.clientNotes());` before mutating, then after `noteRepository.flush();` log:
  `log.info("product.client_note actor=client officeId={} listId={} productId={} clientId={} cleared={} changed={}", officeId, listId, productId, clientId, request.clientNotes() == null, changed);`
- In `recordActivity`: after `activity.record(listId);` log:
  `log.info("list.opened actor=client officeId={} listId={} clientId={}", officeId, listId, clientId);`

In `ListAccessService.java`:
- Add `private static final Logger log = LoggerFactory.getLogger(ListAccessService.class);`.
- In `resolve`: after the `ListAccessPolicy.permits(user, list)` check passes, log:
  `log.info("list.share_link result=opened officeId={} listId={} userId={} role={}", user.getOfficeId(), list.getId(), user.getId(), user.getRole());`

- [ ] **Step 4: Run tests to verify they pass**

Run (from `api/`):
`./mvnw test -Dtest='ClientDomainEventLoggingTest,ClientShoppingListControllerTest,PublicListControllerTest,ListActivityControllerTest'`
Expected: PASS (0 failures, 0 errors).

- [ ] **Step 5: Commit**

```bash
git add api/src/main/java/br/com/fluiar/selecao/service/ClientShoppingListService.java \
  api/src/main/java/br/com/fluiar/selecao/service/ListAccessService.java \
  api/src/test/java/br/com/fluiar/selecao/config/ClientDomainEventLoggingTest.java
git commit -m "Log client and share-link domain events."
```

---

### Task 3: API — Admin Domain Event Logs

**Files:**
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ClientService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ShoppingListService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/RoomService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ProductImageService.java`
- Test: Create `api/src/test/java/br/com/fluiar/selecao/config/AdminDomainEventLoggingTest.java`

**Interfaces:**
- Consumes: `ProductUnit.LUMP_SUM` from Task 1, `ApiIntegrationTest`, `OutputCaptureExtension`.
- Produces: SLF4J `log.info` lines:
  - `ClientService`: `client result=created|updated|deleted officeId={} clientId={}`
  - `ShoppingListService`: `list result=created|updated officeId={} listId={} clientId={}`, `list result=deleted officeId={} listId={}`, `list result=share_token_rotated officeId={} listId={}`, `list.opened actor=admin officeId={} listId={}`
  - `RoomService`: `room result=created|renamed|deleted officeId={} listId={} roomId={}`, `room result=reordered officeId={} listId={} count={}`
  - `ProductService`: `product result=created|updated officeId={} listId={} roomId={} productId={} unit={} bought={}`, `product.purchase actor=admin officeId={} listId={} productId={} bought={} changed={}`, `product result=quantity_updated officeId={} listId={} productId={}`, `product result=deleted officeId={} listId={} productId={}`
  - `ProductImageService`: `product.image result=updated officeId={} listId={} productId={} imageId={}`, `product.image result=deleted officeId={} listId={} productId={}`

- [ ] **Step 1: Write failing integration tests in `AdminDomainEventLoggingTest.java`**

Create `api/src/test/java/br/com/fluiar/selecao/config/AdminDomainEventLoggingTest.java` extending `ApiIntegrationTest`, with `@ExtendWith(OutputCaptureExtension.class)`:
- `adminCrudAndPurchaseActionsEmitStructuredLogsWithoutPiiOrSecrets`:
  - Creates client with name `"Cliente Privado"`, email `"privado@fluiar.com.br"`, phone `"31988887777"`, cpf `"52998224725"` (`201`), updates (`200`), then later deletes (`204`) → asserts `client result=created`, `client result=updated`, `client result=deleted` with `officeId` and `clientId`.
  - Creates list `"Lista Secreta"` (`201`), updates (`200`), rotates share token (`POST /api/lists/{id}/share-token`, `200`, capturing `rotatedToken`), records activity (`POST /api/lists/{id}/activity`, `204`), and deletes a second list (`204`) → asserts `list result=created`, `list result=updated`, `list result=share_token_rotated`, `list.opened actor=admin`, `list result=deleted`.
  - Creates two rooms (`201`), renames one (`200`), reorders both (`200`), deletes one (`204`) → asserts `room result=created`, `room result=renamed`, `room result=reordered officeId=<officeId> listId=<listId> count=2`, `room result=deleted`.
  - Creates product `"Sofá Confidencial"` with `unit: "LUMP_SUM"`, `quantity: 1`, `notes: "Obs interna privada"` (`201`), updates it (`200`), uploads valid PNG image (`PUT /api/products/{id}/image`, `200`) and deletes image (`DELETE /api/products/{id}/image`, `204`), sends `PATCH` with `{"bought": true}` (`200`) → `changed=true`, repeats `{"bought": true}` (`200`) → `changed=false`, sends `PATCH` with `{"bought": false, "quantity": 2}` (`200`) → both `product.purchase actor=admin ... bought=false changed=true` and `product result=quantity_updated`, and deletes product (`204`) → `product result=deleted`.
  - Asserts `output.getOut()` contains `product result=created ... unit=LUMP_SUM bought=false`, `product.image result=updated ... imageId=`, `product.image result=deleted`, and does NOT contain `"Cliente Privado"`, `"privado@fluiar.com.br"`, `"31988887777"`, `"52998224725"`, `"Lista Secreta"`, `"Sofá Confidencial"`, `"Obs interna privada"`, or `rotatedToken`.
- `failedAdminMutationsEmitNoSuccessEventLogs`:
  - Cross-office `DELETE` on client/list/room/product (`404`), duplicate room rename (`409`), combined `PATCH /api/products/{id}` with `{"bought": true, "quantity": 1.5}` on a `LUMP_SUM` product (`400`), and invalid non-image bytes upload (`400`).
  - Captures output around only the failing calls (or creates fixtures in a helper before asserting no `result=deleted`, `result=renamed`, `product.purchase`, `product result=quantity_updated`, `product.image` lines were emitted for the failing resource IDs).

- [ ] **Step 2: Run the new test class to verify it fails**

Run (from `api/`):
`./mvnw test -Dtest=AdminDomainEventLoggingTest`
Expected: FAIL on assertions expecting `client result=created ...`.

- [ ] **Step 3: Add `log.info` calls to the 5 admin services**

- `ClientService.java`: add `Logger`; log after `saveAndFlush` (`created`), after `flush` (`updated`), and after `deleted > 0` check (`deleted`).
- `ShoppingListService.java`: reuse existing `log`; log after `activity.record` in `create` (`list result=created`), `update` (`list result=updated`), `rotateShareToken` (`list result=share_token_rotated`), `recordActivity` (`list.opened actor=admin`), and after `deleted > 0` check in `delete` (`list result=deleted`).
- `RoomService.java`: add `Logger`; log after `activity.recordHumanChange(list)` in `create`, `rename`, `delete`, and `reorder`.
- `ProductService.java`: reuse existing `log`;
  - in `create` and `update`: log `product result=created|updated officeId={} listId={} roomId={} productId={} unit={} bought={}` after `activity.recordHumanChange(list)`.
  - in `updateStatus`: capture `boolean previousBought = product.isBought();` before mutations, run `requireValidQuantity` and apply BOTH mutations and `activity.recordHumanChange(list)` FIRST, and ONLY THEN emit `product.purchase actor=admin ...` (if `request.bought() != null`) and `product result=quantity_updated ...` (if `request.quantity() != null`).
  - in `delete`: after `deleted > 0` and `activity.recordHumanChange(list)`, log `product result=deleted officeId={} listId={} productId={}`.
- `ProductImageService.java`: add `Logger`; log after `activity.recordHumanChange(list)` in `replace` and `delete`.

- [ ] **Step 4: Run affected tests and full API verification**

Run (from `api/`):
`./mvnw test -Dtest='AdminDomainEventLoggingTest,ClientControllerTest,ShoppingListControllerTest,RoomControllerTest,ProductControllerTest,ProductImageControllerTest'`
Expected: PASS (0 failures, 0 errors).

- [ ] **Step 5: Commit**

```bash
git add api/src/main/java/br/com/fluiar/selecao/service/ClientService.java \
  api/src/main/java/br/com/fluiar/selecao/service/ShoppingListService.java \
  api/src/main/java/br/com/fluiar/selecao/service/RoomService.java \
  api/src/main/java/br/com/fluiar/selecao/service/ProductService.java \
  api/src/main/java/br/com/fluiar/selecao/service/ProductImageService.java \
  api/src/test/java/br/com/fluiar/selecao/config/AdminDomainEventLoggingTest.java
git commit -m "Log administrative domain events across core services."
```

---

### Task 4: UI (`ui/nextjs/`) and Docs — `"Verba"` (`LUMP_SUM`) Product Unit

**Files:**
- Modify: `ui/nextjs/lib/quantity.js`
- Modify: `ui/nextjs/lib/validation.js` (update JSDoc/comment at line 4)
- Modify: `ui/nextjs/components/produtos/ProductForm.js`
- Modify: `ui/nextjs/components/produtos/actions.js`
- Modify: `ui/nextjs/components/listas/queries.server.js` (update `@typedef` union)
- Modify: `README.md` (document `LUMP_SUM` unit + deploy/rollback note)
- Test: `ui/nextjs/lib/quantity.test.js`
- Test: `ui/nextjs/lib/format.test.js`
- Test: `ui/nextjs/components/produtos/ProductForm.test.js`
- Test: `ui/nextjs/components/produtos/actions.test.js`
- Test: `ui/nextjs/components/lista/RoomTable.test.js`
- Test: `ui/nextjs/components/client-shopping/ClientShoppingList.test.js`
- Test: `ui/nextjs/components/lista/PrintSheet.test.js`
- Test: `ui/nextjs/app/routes.test.js`

**Interfaces:**
- Consumes: API `unit: 'LUMP_SUM'` from Task 1.
- Produces in `ui/nextjs/lib/quantity.js`:
  - `UNIT_OPTIONS`: `[{ value: 'UNIT', label: 'Unidades' }, { value: 'SQUARE_METER', label: 'm²' }, { value: 'LUMP_SUM', label: 'Verba' }]`
  - `unitLabel(unit)`: `'m²'` for `'SQUARE_METER'`, `'vb.'` for `'LUMP_SUM'`, `'un.'` otherwise
  - `isProductUnit(unit)`: `true` iff `unit` is in `UNIT_OPTIONS` values (`'UNIT'`, `'SQUARE_METER'`, `'LUMP_SUM'`)
  - `formatQuantity(quantity, unit)`: `"<n> vb."` for `'LUMP_SUM'`

- [ ] **Step 1: Write failing UI tests for `"Verba"` (`LUMP_SUM`)**

Update/add tests across:
- `ui/nextjs/lib/quantity.test.js`:
  - Update `UNIT_OPTIONS` expectation to include `{ value: 'LUMP_SUM', label: 'Verba' }`.
  - Assert `unitLabel('LUMP_SUM') === 'vb.'`, `formatQuantity(1, 'LUMP_SUM') === '1 vb.'`, `formatQuantity(2, 'LUMP_SUM') === '2 vb.'`.
  - Assert `isProductUnit('UNIT')`, `isProductUnit('SQUARE_METER')`, `isProductUnit('LUMP_SUM')` are `true`, and `isProductUnit('OTHER')`, `isProductUnit('')`, `isProductUnit(null)` are `false`.
  - Assert `validateQuantity` rejects `'1,5'`, `'0'`, `'1000'` with `QUANTITY_UNIT_INVALID` and accepts `'1'`, `'999'` for `'LUMP_SUM'`, and `validateField('quantity', { quantity: '2,5' }, quantityRule('LUMP_SUM')) === QUANTITY_UNIT_INVALID`.
- `ui/nextjs/lib/format.test.js`:
  - Assert `priceText({ unit: 'LUMP_SUM', quantity: 1, unitPrice: 5000 })` matches `/R\$\s5\.000,00/` without `×`, and `priceText({ unit: 'LUMP_SUM', quantity: 2, unitPrice: 5000 })` matches `/2 vb\. × R\$\s5\.000,00/`.
- `ui/nextjs/components/produtos/ProductForm.test.js`:
  - Selecting `'LUMP_SUM'` keeps the integer stepper (`Aumentar`/`Diminuir`), clicking `Aumentar` sets `'2'`, submitting sends `{ quantity: 2, unit: 'LUMP_SUM' }`.
  - Switching from `'SQUARE_METER'` with `'12,5'` directly to `'LUMP_SUM'` shows `QUANTITY_UNIT_INVALID`, blocks save, keeps stepper, and clicking `Aumentar` yields `'13'`.
  - Opening an existing `{ ...PRODUCT, unit: 'LUMP_SUM', quantity: 2 }` product shows `'LUMP_SUM'`, `'2'`, and the stepper.
- `ui/nextjs/components/produtos/actions.test.js`:
  - `saveProduct` accepts `{ ...BODY, quantity: 2, unit: 'LUMP_SUM' }` on both `POST` and `PUT`, and rejects `{ ...BODY, unit: 'INVALID' }`.
- `ui/nextjs/components/lista/RoomTable.test.js`:
  - `LUMP_SUM` item (`quantity: 2, unitPrice: 500`) shows `'2'`, `'vb.'`, and `/2 vb\. × R\$\s500,00/`; inline decimal `'1,5'` shows `QUANTITY_UNIT_INVALID` and does not call `onQty`; valid integer `'3'` calls `onQty(id, 3)`.
- `ui/nextjs/components/client-shopping/ClientShoppingList.test.js`:
  - Add a `LUMP_SUM` product (`quantity: 2`) to the quantities test and assert `'2 vb.'` is rendered.
- `ui/nextjs/components/lista/PrintSheet.test.js`:
  - Assert a selected `LUMP_SUM` product (`quantity: 1`) renders `'1 vb.'`.
- `ui/nextjs/app/routes.test.js`:
  - Update the `<option>` values assertion to end with `'UNIT', 'SQUARE_METER', 'LUMP_SUM'`.

- [ ] **Step 2: Run the affected Vitest files to verify they fail**

Run (from `ui/nextjs/`):
`npx vitest run lib/quantity.test.js lib/format.test.js components/produtos/ProductForm.test.js components/produtos/actions.test.js components/lista/RoomTable.test.js components/client-shopping/ClientShoppingList.test.js components/lista/PrintSheet.test.js app/routes.test.js`
Expected: FAIL on the new `LUMP_SUM` / `Verba` / `vb.` assertions.

- [ ] **Step 3: Implement `"Verba"` (`LUMP_SUM`) across the UI and update `README.md`**

- `ui/nextjs/lib/quantity.js`:
  - Add `{ value: 'LUMP_SUM', label: 'Verba' }` to `UNIT_OPTIONS`.
  - Define a label map (`UNIT_LABELS = { UNIT: 'un.', SQUARE_METER: 'm²', LUMP_SUM: 'vb.' }`), update `unitLabel = (unit) => UNIT_LABELS[unit] ?? UNIT_LABELS.UNIT`, and export `isProductUnit = (unit) => Object.hasOwn(UNIT_LABELS, unit)`.
- `ui/nextjs/lib/validation.js`: update comment at line 4 to `quantity: 'UNIT' | 'SQUARE_METER' | 'LUMP_SUM'`.
- `ui/nextjs/components/produtos/ProductForm.js`: change `const isUnit = f.values.unidade === 'UNIT';` to `const isIntegerUnit = f.values.unidade !== 'SQUARE_METER';` (and use `isIntegerUnit` for the stepper ternary).
- `ui/nextjs/components/produtos/actions.js`: import `isProductUnit` from `@/lib/quantity` and replace the local `isUnit` check with `isProductUnit`.
- `ui/nextjs/components/listas/queries.server.js`: update `@typedef` `unit` union to `'UNIT' | 'SQUARE_METER' | 'LUMP_SUM'`.
- `README.md`: update the `unit` field description (`UNIT`, `SQUARE_METER`, or `LUMP_SUM` — integer `1..999` for `UNIT` and `LUMP_SUM`) and add the `V16` / `LUMP_SUM` deploy/rollback note under `## Deploy note`.

- [ ] **Step 4: Run UI tests, lint, and build**

Run (from `ui/nextjs/`):
`npx vitest run lib/quantity.test.js lib/format.test.js components/produtos/ProductForm.test.js components/produtos/actions.test.js components/lista/RoomTable.test.js components/client-shopping/ClientShoppingList.test.js components/lista/PrintSheet.test.js app/routes.test.js && npm run lint && npm test`
Expected: all Vitest suites pass; `npm run lint` reports 0 errors (only the two known `@next/next/no-img-element` warnings).

- [ ] **Step 5: Commit**

```bash
git add ui/nextjs/lib/quantity.js ui/nextjs/lib/quantity.test.js \
  ui/nextjs/lib/validation.js ui/nextjs/lib/format.test.js \
  ui/nextjs/components/produtos/ProductForm.js ui/nextjs/components/produtos/ProductForm.test.js \
  ui/nextjs/components/produtos/actions.js ui/nextjs/components/produtos/actions.test.js \
  ui/nextjs/components/lista/RoomTable.test.js \
  ui/nextjs/components/client-shopping/ClientShoppingList.test.js \
  ui/nextjs/components/lista/PrintSheet.test.js \
  ui/nextjs/components/listas/queries.server.js \
  ui/nextjs/app/routes.test.js \
  README.md
git commit -m "Add the Verba product unit to the UI and docs."
```

---

### Final Verification Gate (after all tasks, before finishing)

- From `.worktrees/domain-event-logs/api/`: `./mvnw verify` → `BUILD SUCCESS`, 0 failures, 0 errors, 0 skipped.
- From `.worktrees/domain-event-logs/ui/nextjs/`: `npm run lint` (0 errors, only the two known warnings) and `npm test` (all tests pass).
- Run mandatory independent `code-quality-reviewer` subagent review over the full branch diff (`main..HEAD`) before reporting completion.
