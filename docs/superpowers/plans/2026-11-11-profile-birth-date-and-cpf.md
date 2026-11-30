# Data de nascimento e CPF no perfil — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** O cadastro de perfil ganha data de nascimento e CPF, opcionais, validados igual na UI e na API, e mostrados na página do perfil.

**Architecture:** Duas colunas novas em `clients` (`birth_date date`, `cpf varchar(11)`). `ClientRequest` normaliza o CPF e o valida com um `@ValidCpf` novo, que reaproveita a regra de CPF de `ValidTaxDocument`. O intervalo da data (1900 até hoje) é conferido em `ClientService` com o `Clock` injetado. Na UI, `lib/format.js` ganha máscaras e conversão dd/mm/aaaa <-> ISO, `lib/validation.js` ganha as regras `cpf` e `birthDate`, e `ClientForm` e a página do perfil usam isso.

**Tech Stack:** Java 25 / Spring Boot 4.1 / PostgreSQL 18 / Flyway / Testcontainers; Next.js 15 / React 19 / Vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-11-profile-birth-date-and-cpf-design.md` (leia junto).

## Global Constraints

- Os dois campos são opcionais. Vazio na UI vira `null` na API. CPF não é único.
- JSON: `birthDate` (`"yyyy-mm-dd"` ou `null`) e `cpf` (11 dígitos ou `null`), logo depois de `phone` em `ClientResponse` e `ClientDetailResponse`. `ClientSummaryResponse` não muda.
- Mensagens exatas, iguais em `ErrorMessages.java` e `ui/nextjs/lib/validation.js`: CPF "Digite um CPF válido."; data "Digite uma data de nascimento válida, como 25/03/1985.".
- Data válida: data real do calendário, de `1900-01-01` até hoje no fuso America/Sao_Paulo (API: `LocalDate.now(clock)`; UI: Intl com `timeZone: 'America/Sao_Paulo'`).
- CPF válido: 11 dígitos, dígitos verificadores oficiais, não todos iguais. CNPJ é recusado.
- Texto visível em português do Brasil; código, JSON e testes em inglês.
- CPF e data nunca em logs nem em respostas de `/api/client/**`.
- Sem dependências novas. Migração nova `V13__add_client_birth_date_and_cpf.sql`; nunca editar migrações aplicadas.
- Processo (`AGENTS.md`): TDD, KISS, sem mudanças não relacionadas. **Commits só com autorização do usuário.** Mensagem: uma frase curta no imperativo terminada em ponto, com o trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. `git status` antes de `git add`.
- Comandos: API em `api/` com `./mvnw`; UI em `ui/nextjs/` com `npm`/`npx`. Antes de terminar: `./mvnw verify` e `npm test && npm run lint`. Nenhuma rota muda, então `npm run build` não é obrigatório.

## Review Focus

1. **Perto da meia-noite, "hoje" é o dia de São Paulo, não o de UTC**: às 23:30 de 11/11/2026 em São Paulo (02:30Z do dia 12), 11/11/2026 é aceito e 12/11/2026 é recusado. Testes na Task 1 (API) e na Task 2 (UI).
2. **Mostrar a data gravada não pode voltar um dia**: `new Date('1985-03-25')` é meia-noite UTC e, no Brasil, vira 24/03. `formatIsoDate` converte pelo texto, sem `Date`. Teste na Task 2.
3. **Data impossível**: 31/04/1985 e 29/02/2023 recusadas, 29/02/2024 aceita, na UI; `"2023-02-29"` no JSON responde 400 na API. Testes nas Tasks 1 e 2.
4. **Apagar os campos na edição limpa o dado**: a UI envia `null` e a API grava `null`, sem manter o valor antigo. Testes nas Tasks 1 e 3.
5. **A conta `CLIENT` nunca recebe CPF nem data de nascimento**: as respostas de `/api/client/lists` não contêm esses valores. Teste na Task 1.

---

### Task 1: API — colunas, validação e respostas

**Files:**
- Create: `api/src/main/resources/db/migration/V13__add_client_birth_date_and_cpf.sql`
- Create: `api/src/main/java/br/com/fluiar/selecao/dto/ValidCpf.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ValidTaxDocument.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/model/Client.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/dto/ClientRequest.java`, `ClientResponse.java`, `ClientDetailResponse.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/service/ClientService.java`
- Modify: `api/src/main/java/br/com/fluiar/selecao/exception/ErrorMessages.java`
- Modify (callers of `new Client(`, pass `null, null` at the end): `api/src/test/java/br/com/fluiar/selecao/repository/SummaryQueriesTest.java`, `security/PrivateListAccessTest.java`, `service/ClientInvitationServiceTest.java`, `service/ClientShoppingListServiceTest.java`
- Test: `api/src/test/java/br/com/fluiar/selecao/controller/ClientControllerTest.java`, `dto/ValidTaxDocumentTest.java`, `controller/ClientShoppingListControllerTest.java`

**Interfaces:**
- Consumes: nada de outras tasks.
- Produces (usado pela Task 3 via HTTP): `POST/PUT /api/clients` aceitam `birthDate` e `cpf`; respostas de criar/editar e `GET /api/clients/{id}` devolvem `birthDate` (`"1985-03-25"` ou `null`) e `cpf` (`"52998224725"` ou `null`). Erros de campo em `errors.birthDate` e `errors.cpf`.

- [ ] **Step 1: Write the failing tests**

Em `ClientControllerTest` (os helpers `requestCreate`/`requestUpdate` recebem `Map<String, String>`; use `HashMap` para valores `null`, porque `Map.of` não aceita `null`):

```java
private static final String CPF = "52998224725";
private static final String CPF_AS_TYPED = "529.982.247-25";
private static final String BIRTH_DATE = "1985-03-25";
private static final String CPF_MESSAGE = "Digite um CPF válido.";
private static final String BIRTH_DATE_MESSAGE = "Digite uma data de nascimento válida, como 25/03/1985.";
/** 23:30 of 2026-11-11 in São Paulo, already 2026-11-12 in UTC. */
private static final Instant SAO_PAULO_LATE_EVENING = Instant.parse("2026-11-12T02:30:00Z");

/** NEW_CLIENT_DATA plus the two optional fields; either may be null. */
private static Map<String, String> withPersonalData(String birthDate, String cpf) { ... }

@Test
void createClientStoresBirthDateAndCompactCpf() {
    // requestCreate(paula, withPersonalData(BIRTH_DATE, CPF_AS_TYPED))
    // -> 201, $.birthDate == BIRTH_DATE, $.cpf == CPF
    // requestClient(paula, id) -> $.birthDate == BIRTH_DATE, $.cpf == CPF
}

@Test
void createClientWithoutBirthDateAndCpfLeavesThemEmpty() {
    // requestCreate(paula, NEW_CLIENT_DATA) -> 201, $.birthDate isNull, $.cpf isNull
    // requestCreate(paula, withPersonalData(null, "  ")) -> 201, $.cpf isNull
}

@Test
void updateClientClearsBirthDateAndCpf() {
    // create with withPersonalData(BIRTH_DATE, CPF)
    // requestUpdate(paula, id, withPersonalData(null, null)) -> 200
    // requestClient -> $.birthDate isNull, $.cpf isNull
}

@ParameterizedTest
@ValueSource(strings = {"529.982.247-24", "111.111.111-11", "5299822472", "11.222.333/0001-81"})
void invalidCpfIsReported(String cpf) {
    // requestCreate(paula, withPersonalData(null, cpf)) -> 400, $.errors.cpf == CPF_MESSAGE
}

@Test
void birthDateGoesFrom1900ToTodayInSaoPaulo() {
    doReturn(SAO_PAULO_LATE_EVENING).when(testClock).instant();
    // "2026-11-11" -> 201; "1900-01-01" -> 201
    // "2026-11-12" -> 400, $.errors.birthDate == BIRTH_DATE_MESSAGE
    // "1899-12-31" -> 400, $.errors.birthDate == BIRTH_DATE_MESSAGE
}

@Test
void updateRejectsAFutureBirthDateAndKeepsTheStoredOne() {
    doReturn(SAO_PAULO_LATE_EVENING).when(testClock).instant();
    // create with withPersonalData(BIRTH_DATE, null)
    // requestUpdate with "2026-11-12" -> 400, $.errors.birthDate == BIRTH_DATE_MESSAGE
    // requestClient -> $.birthDate == BIRTH_DATE
}

@ParameterizedTest
@ValueSource(strings = {"2023-02-29", "25/03/1985"})
void birthDateThatIsNotAnIsoCalendarDateIsRejected(String birthDate) {
    // requestCreate -> 400, $.detail == INVALID_REQUEST ("Revise os dados enviados.")
}
```

Em `ValidTaxDocumentTest`:

```java
@Test
void cpfCheckAcceptsOnlyAValidCpf() {
    assertThat(ValidTaxDocument.Validator.isValidCpf("52998224725")).isTrue();
    assertThat(ValidTaxDocument.Validator.isValidCpf("52998224724")).isFalse();
    assertThat(ValidTaxDocument.Validator.isValidCpf("11111111111")).isFalse();
    assertThat(ValidTaxDocument.Validator.isValidCpf("5299822472A")).isFalse();
    assertThat(ValidTaxDocument.Validator.isValidCpf("11222333000181")).isFalse();
    assertThat(ValidTaxDocument.Validator.isValidCpf(null)).isFalse();
}
```

Em `ClientShoppingListControllerTest`, `clientResponsesNeverIncludeTheProfileCpfOrBirthDate`: com os helpers já existentes na classe, crie uma conta `CLIENT` com uma lista; grave os dados direto no banco (`jdbc.update("update clients set cpf = ?, birth_date = ? where id = ?", "52998224725", java.sql.Date.valueOf("1985-03-25"), clientId)`); peça o índice e o detalhe da lista como essa conta; afirme que o corpo de cada resposta (texto) não contém `"52998224725"` nem `"1985-03-25"`.

- [ ] **Step 2: Run the tests to verify they fail**

Run (em `api/`): `./mvnw test -Dtest='ClientControllerTest,ValidTaxDocumentTest,ClientShoppingListControllerTest'`
Expected: FAIL na compilação (`isValidCpf` não existe). O teste de `ClientShoppingListControllerTest` só falha depois que as colunas existem; ele é uma trava de regressão e passa assim que a migração roda.

- [ ] **Step 3: Implement**

- Migração `V13__add_client_birth_date_and_cpf.sql`:
  ```sql
  alter table clients
      add column birth_date date,
      add column cpf varchar(11);
  ```
- `ErrorMessages`: `CPF_INVALID = "Digite um CPF válido."` e `BIRTH_DATE_INVALID = "Digite uma data de nascimento válida, como 25/03/1985."`.
- `ValidTaxDocument.Validator`: extraia `public static boolean isValidCpf(String compact)` (null -> false; 11 caracteres, todos dígitos, não todos iguais, dígitos verificadores). `isValid` passa a usar esse método no caso de 11 caracteres. Os testes atuais de `ValidTaxDocumentTest` continuam passando.
- `ValidCpf`: anotação de campo com a mesma forma de `ValidTaxDocument`, `message()` padrão `ErrorMessages.CPF_INVALID`, validador `value == null || ValidTaxDocument.Validator.isValidCpf(value)`. Javadoc de uma linha: CPF compacto como `Inputs.compactCode` deixa; `null` é aceito.
- `Client`: `public static final LocalDate BIRTH_DATE_MIN = LocalDate.of(1900, 1, 1);` campos `LocalDate birthDate` e `String cpf`; construtor `Client(UUID officeId, String name, String email, String phone, LocalDate birthDate, String cpf)`; `update(String name, String email, String phone, LocalDate birthDate, String cpf)`; `getBirthDate()`, `getCpf()`.
- `ClientRequest`: componentes novos depois de `phone`: `LocalDate birthDate, @ValidCpf String cpf`; no construtor compacto, `cpf = Inputs.compactCode(cpf);` (vazio vira `null`; letras continuam e falham na validação).
- `ClientResponse` e `ClientDetailResponse`: `LocalDate birthDate, String cpf` logo depois de `phone`, preenchidos em `of(...)`.
- `ClientService`: recebe `Clock clock` no construtor; método privado `requireValidBirthDate(LocalDate birthDate)` lança `ApiException.invalidField("birthDate", ErrorMessages.BIRTH_DATE_INVALID)` quando a data não é `null` e é anterior a `Client.BIRTH_DATE_MIN` ou posterior a `LocalDate.now(clock)`. Chame no começo de `create` e de `update`; passe `birthDate` e `cpf` para o construtor e para `update`.
- Chamadas de `new Client(` nos testes listados: acrescente `null, null`.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./mvnw test -Dtest='ClientControllerTest,ValidTaxDocumentTest,ClientShoppingListControllerTest'` -> PASS. Depois `./mvnw verify` -> BUILD SUCCESS.

- [ ] **Step 5: Commit (só com autorização)**

```bash
git status
git add api/
git commit -m "Add optional birth date and CPF to client profiles in the API."
```

---

### Task 2: UI — máscaras, conversão de data e regras de validação

**Files:**
- Modify: `ui/nextjs/lib/format.js`, `ui/nextjs/lib/validation.js`
- Test: `ui/nextjs/lib/format.test.js`, `ui/nextjs/lib/validation.test.js`

**Interfaces:**
- Consumes: nada.
- Produces (usado pela Task 3), em `lib/format.js`:
  - `maskCpf(value: string) -> string` (só dígitos, até 11, pontuação progressiva)
  - `maskDate(value: string) -> string` (só dígitos, até 8, barras progressivas)
  - `formatIsoDate(iso: string | null | undefined) -> string` (`'1985-03-25'` -> `'25/03/1985'`; vazio -> `''`)
  - `toIsoDate(text: string) -> string | null` (`'25/03/1985'` -> `'1985-03-25'`; incompleta ou impossível -> `null`)
  - `todayIsoDate(now = new Date()) -> string` (dia de São Paulo, `yyyy-mm-dd`)
- Produces, em `lib/validation.js`: regras de campo `cpf: true` e `birthDate: true` (as duas aceitam vazio); comentário do topo atualizado com as duas.

- [ ] **Step 1: Write the failing tests**

`lib/format.test.js`:

```js
test('CPF and date masks keep only digits and add punctuation while typing', () => {
  expect(maskCpf('529')).toBe('529');
  expect(maskCpf('5299')).toBe('529.9');
  expect(maskCpf('5299822')).toBe('529.982.2');
  expect(maskCpf('529982247253')).toBe('529.982.247-25');
  expect(maskCpf('a529.982.247-25')).toBe('529.982.247-25');
  expect(maskDate('2')).toBe('2');
  expect(maskDate('250')).toBe('25/0');
  expect(maskDate('25031')).toBe('25/03/1');
  expect(maskDate('250319851')).toBe('25/03/1985');
});

test('ISO dates convert to and from dd/mm/aaaa without a time zone shift', () => {
  expect(formatIsoDate('1985-03-25')).toBe('25/03/1985');
  expect(formatIsoDate(null)).toBe('');
  expect(toIsoDate('25/03/1985')).toBe('1985-03-25');
  expect(toIsoDate('29/02/2024')).toBe('2024-02-29');
  expect(toIsoDate('29/02/2023')).toBeNull();
  expect(toIsoDate('31/04/1985')).toBeNull();
  expect(toIsoDate('25/03/85')).toBeNull();
  expect(toIsoDate('')).toBeNull();
});

test('today is the Sao Paulo calendar day', () => {
  expect(todayIsoDate(new Date('2026-11-12T02:30:00Z'))).toBe('2026-11-11');
});
```

`lib/validation.test.js`:

```js
const CPF_MESSAGE = 'Digite um CPF válido.';
const BIRTH_DATE_MESSAGE = 'Digite uma data de nascimento válida, como 25/03/1985.';

test('cpf accepts a valid CPF with or without punctuation and nothing else', () => {
  for (const cpf of ['529.982.247-25', '52998224725', '']) expect(validateField('cpf', { cpf }, { cpf: true })).toBe('');
  for (const cpf of ['529.982.247-24', '111.111.111-11', '529.982.247', '11.222.333/0001-81'])
    expect(validateField('cpf', { cpf }, { cpf: true })).toBe(CPF_MESSAGE);
});

test('birth date accepts real dates from 1900 to today in Sao Paulo', () => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date('2026-11-12T02:30:00Z'));
  for (const d of ['11/11/2026', '01/01/1900', '29/02/2024', '']) expect(validateField('d', { d }, { birthDate: true })).toBe('');
  for (const d of ['12/11/2026', '31/12/1899', '29/02/2023', '25/03/85'])
    expect(validateField('d', { d }, { birthDate: true })).toBe(BIRTH_DATE_MESSAGE);
  vi.useRealTimers();
});
```

- [ ] **Step 2: Run the tests to verify they fail**

Run (em `ui/nextjs/`): `npx vitest run lib/format.test.js lib/validation.test.js`
Expected: FAIL (`maskCpf is not a function` / mensagens vazias).

- [ ] **Step 3: Implement**

- `maskCpf`/`maskDate` seguem o estilo de `maskPhone`. `todayIsoDate` usa um `Intl.DateTimeFormat('en-CA', { timeZone: TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit' })`, que formata como `yyyy-mm-dd`. `formatIsoDate` divide o texto ISO, sem `Date`.
- `toIsoDate` (o teste não fixa como detectar data impossível, por isso o algoritmo):
  ```js
  export function toIsoDate(text) {
    const match = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(String(text ?? '').trim());
    if (!match) return null;
    const [, day, month, year] = match;
    const date = new Date(Date.UTC(Number(year), Number(month) - 1, Number(day)));
    const iso = `${year}-${month}-${day}`;
    return date.toISOString().slice(0, 10) === iso ? iso : null;
  }
  ```
- `validation.js`: mensagens `CPF_MESSAGE = 'Digite um CPF válido.'` e `BIRTH_DATE_MESSAGE = 'Digite uma data de nascimento válida, como 25/03/1985.'`; `BIRTH_DATE_MIN = '1900-01-01'`. Em `validateField`, junto das regras `zipCode`/`taxDocument`:
  - `if (v && rule.cpf && !validCpf(v.replace(CODE_SEPARATORS, ''))) return CPF_MESSAGE;`
  - `if (v && rule.birthDate && !isValidBirthDate(v)) return BIRTH_DATE_MESSAGE;` onde `isValidBirthDate` (privada) é `toIsoDate(v)` não nulo, `>= BIRTH_DATE_MIN` e `<= todayIsoDate()` (comparação de texto ISO). Importe `toIsoDate` e `todayIsoDate` de `./format`.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `npx vitest run lib/format.test.js lib/validation.test.js` -> PASS.

- [ ] **Step 5: Commit (só com autorização)**

```bash
git status
git add ui/nextjs/lib/
git commit -m "Add CPF and birth date masks and validation rules to the UI."
```

---

### Task 3: UI — formulário do perfil e página do perfil

**Files:**
- Modify: `ui/nextjs/components/clientes/Clientes.js` (`ClientForm`)
- Modify: `ui/nextjs/components/clientes/queries.server.js` (typedef `ClientResponse`: `birthDate: string | null, cpf: string | null`)
- Modify: `ui/nextjs/test-support/fixtures.js` (`CLIENT` ganha `birthDate: null, cpf: null`, como a API devolve)
- Modify: `ui/nextjs/app/(app)/(admin)/perfis/[id]/page.js`
- Test: `ui/nextjs/components/clientes/Clientes.test.js`
- Create test: `ui/nextjs/app/(app)/(admin)/perfis/[id]/page.test.js`

**Interfaces:**
- Consumes: Task 1 (campos `birthDate`/`cpf` e erros `errors.birthDate`/`errors.cpf`); Task 2 (`maskCpf`, `maskDate`, `formatIsoDate`, `toIsoDate`, regras `cpf`/`birthDate`).
- Produces: nada para outras tasks.

- [ ] **Step 1: Write the failing tests**

`Clientes.test.js`. Os rótulos ficam "Data de nascimento (opcional)" e "CPF (opcional)", então busque por regex (`/Data de nascimento/`, `/CPF/`).

- Atualize as expectativas exatas de `saveClient` em 'a masked phone is sent as digits...' e 'editing uses the persisted client...' para incluir `birthDate: null, cpf: null`.
- Testes novos:

```js
test('birth date and CPF are masked while typing and sent as an ISO date and digits', async () => {
  render(wrapper(<ClientForm />));
  fill();
  fireEvent.change(screen.getByLabelText(/Data de nascimento/), { target: { value: '25031985' } });
  fireEvent.change(screen.getByLabelText(/CPF/), { target: { value: '52998224725' } });
  expect(screen.getByLabelText(/Data de nascimento/).value).toBe('25/03/1985');
  expect(screen.getByLabelText(/CPF/).value).toBe('529.982.247-25');
  submit();
  await waitFor(() => expect(push).toHaveBeenCalledWith('/perfis/' + CLIENT.id));
  expect(saveClient).toHaveBeenCalledExactlyOnceWith(null, {
    name: 'Ana Lima', email: ME.email, phone: '31999998888', birthDate: '1985-03-25', cpf: '52998224725' });
});

test('an impossible birth date and an invalid CPF stay local with their messages', () => {
  // fill(); birth date '31021985'; CPF '52998224724'; submit()
  // getByText('Digite uma data de nascimento válida, como 25/03/1985.') and getByText('Digite um CPF válido.')
  // saveClient not called
});

test('editing shows the stored birth date and CPF, and clearing them sends null', async () => {
  // render <ClientForm client={{ ...CLIENT, birthDate: '1985-03-25', cpf: '52998224725' }} />
  // values '25/03/1985' and '529.982.247-25'; change both to ''; submit()
  // saveClient called with (CLIENT.id, { name, email, phone: CLIENT.phone, birthDate: null, cpf: null })
});

test('upstream birthDate and cpf errors map back to their fields', async () => {
  // saveClient resolves { ...FAILURE, status: 400, detail: 'Revise os campos destacados.',
  //   errors: { birthDate: 'Digite uma data de nascimento válida, como 25/03/1985.', cpf: 'Digite um CPF válido.' } }
  // fill(); submit(); both inputs end with aria-invalid 'true' and show their messages; push not called
});
```

`perfis/[id]/page.test.js` (copie a forma de `app/(app)/(admin)/dashboard/page.test.js`: mocks de `next/headers` e `next/navigation`, `fetch` com `vi.stubGlobal`, e mocks dos módulos de Server Actions que os componentes da página importam). Responda `http://localhost:8080/api/clients/{CLIENT.id}` com o perfil e `.../api/clients/{CLIENT.id}/access` com a forma usada em `components/client-access/ClientAccessManager.test.js`. Renderize `render(await Page({ params: Promise.resolve({ id: CLIENT.id }) }))`.

```js
test('profile page shows the birth date and CPF when filled', async () => {
  // profile = { ...CLIENT, birthDate: '1985-03-25', cpf: '52998224725' }
  // getByText('Nascimento: 25/03/1985') and getByText('CPF: 529.982.247-25')
});

test('profile page hides the birth date and CPF when empty', async () => {
  // profile = CLIENT -> queryByText(/Nascimento:/) null, queryByText(/CPF:/) null
});
```

- [ ] **Step 2: Run the tests to verify they fail**

Run (em `ui/nextjs/`): `npx vitest run components/clientes/Clientes.test.js "app/(app)/(admin)/perfis/[id]/page.test.js"`
Expected: FAIL (campos não encontrados / payload sem `birthDate`).

- [ ] **Step 3: Implement**

- `ClientForm`:
  - `initial` ganha `nascimento: formatIsoDate(client?.birthDate)` e `cpf: maskCpf(client?.cpf || '')`.
  - `rules` ganha `nascimento: { birthDate: true }` e `cpf: { cpf: true }`.
  - `action` envia também `birthDate: toIsoDate(v.nascimento)` e `cpf: v.cpf.replace(/\D/g, '') || null`.
  - `fieldMap` ganha `birthDate: 'nascimento', cpf: 'cpf'`.
  - Uma segunda `div.row2` depois da de e-mail/telefone, com `TextInput label="Data de nascimento" optional inputMode="numeric" placeholder="dd/mm/aaaa"` e `TextInput label="CPF" optional inputMode="numeric" placeholder="000.000.000-00"`; os `onChange` usam `f.setValue(..., maskDate(...))` e `maskCpf(...)`, como o telefone.
- `perfis/[id]/page.js`: dentro de `.contact`, depois do telefone, `{client.birthDate && <span>Nascimento: {formatIsoDate(client.birthDate)}</span>}` e `{client.cpf && <span>CPF: {maskCpf(client.cpf)}</span>}`. Sem ícones novos.

- [ ] **Step 4: Run the tests to verify they pass**

Run: `npx vitest run components/clientes/Clientes.test.js "app/(app)/(admin)/perfis/[id]/page.test.js"` -> PASS. Depois `npm test && npm run lint` -> todos passam; só o ruído esperado do `CLAUDE.md`.

- [ ] **Step 5: Commit (só com autorização)**

```bash
git status
git add ui/nextjs/
git commit -m "Add birth date and CPF to the profile form and profile page."
```

---

## Verificação final

- `cd api && ./mvnw verify` -> BUILD SUCCESS.
- `cd ui/nextjs && npm test && npm run lint` -> sem falhas.
- Deploy: API (com a `V13`) antes da UI.
