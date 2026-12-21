# Grupos de categorias e tags de produto — design

Data: 2026-12-21

## Intenção

As listas de compras e orçamentação crescem e misturam itens de obra civil com itens de ambientação. Além disso, quem recebe a lista (o cliente) precisa enxergar com clareza o que está embutido no valor de cada item — se inclui apenas material, ou também insumo, frete e mão de obra (como costuma ocorrer em marcenaria).

Para isso:
1. Criamos dois **Grupos** fixos obrigatórios em todos os projetos (**Civil** e **Ambientação**), e reorganizamos as categorias atuais como **Categorias** exclusivas de um dos dois grupos, acrescentando **Climatização** em Civil, **Iluminação decorativa** em Ambientação e **Outros** nos dois.
2. Criamos **Tags** gerenciáveis por escritório (nascendo com 4 pré-criadas: **Material**, **Insumo**, **Frete** e **Mão de obra**), que podem ser atribuídas individualmente (0 a várias) em cada produto e ficam visíveis para a equipe e para o cliente.

## Objetivos

1. Dois grupos fixos obrigatórios (`Civil` e `Ambientação`) em todos os escritórios e listas.
2. Cada categoria pertence exclusivamente a um grupo (`CIVIL` ou `AMBIENTACAO`), com unicidade de nome por `(escritório, grupo)`, permitindo `Outros` nos dois grupos.
3. Catálogo inicial de 22 categorias (14 em Civil + 8 em Ambientação) disponível automaticamente para escritórios existentes (via migração) e novos (via trigger).
4. Formulário de produto escolhe primeiro o **Grupo** e depois a **Categoria** (listando apenas as categorias daquele grupo).
5. Catálogo de **Tags** por escritório gerenciado por admins em `/escritorio` (criar, renomear, exclusão lógica), nascendo com 4 tags pré-criadas (`Material`, `Insumo`, `Frete`, `Mão de obra`).
6. Atribuição opcional de múltiplas tags por produto, exibidas para equipe e cliente.
7. Filtros de **Grupo**, **Categoria** (refinada pelo grupo escolhido) e **Tag** nas telas de lista (admin e cliente).

## Não-objetivos

- Upload ou automação de listas via arquivos `.md` (fora de escopo).
- Criar, renomear, apagar ou reordenar grupos (`Civil` e `Ambientação` são fixos).
- Mover uma categoria existente de um grupo para outro via UI ou API (cada categoria permanece no grupo em que foi criada). *(Decisão do agente)*
- Dividir a lista em abas/seções principais por grupo (a lista continua agrupada por Ambientes).
- Tags no nível da lista (tags são exclusivamente por produto/item).
- Exibir grupo, categoria ou tags na versão de impressão (`PrintSheet` permanece como hoje). *(Decisão do agente)*
- Cores customizadas, ícones ou ordenação manual de categorias ou tags.
- Persistir filtros entre visitas (seguem estado local na tela).

## Anti-objetivos (seria falha mesmo funcionando)

- Salvar um produto com grupo incompatível com sua categoria (ex.: grupo Civil com categoria Marcenaria).
- Apagar uma categoria ou tag remover o vínculo de produtos existentes ou impedir que esses produtos sejam editados.
- Um escritório ver ou usar categorias ou tags de outro escritório.
- Cliente acessar rotas ou endpoints de gestão de categorias ou tags (`/api/office/**`, `/escritorio`).
- Filtros oferecerem categorias ou tags apagadas, ou opções sem nenhum produto na lista.
- Ordem alfabética errada em pt-BR (separar acentos ou maiúsculas/minúsculas).

## Abordagens consideradas

1. **Evolução direta do modelo atual (escolhida):** `CategoryGroup` como enum fixo (`CIVIL`, `AMBIENTACAO`) em `product_categories` (no mesmo padrão de `ProductUnit`), mantendo `products.category_id` como única fonte de verdade do grupo. `ProductTag` espelhando `ProductCategory` (tabela por escritório + tabela de associação produto↔tag, exclusão lógica com `deleted_at`, seed por trigger, CRUD em `/api/office/tags` e gestão em `/escritorio`).
   - *Trade-off:* Mais simples, zero redundância de grupo no produto, 100% alinhado aos padrões do repositório e protege listas antigas quando uma tag é apagada. Só pediria migração para tabela se um dia grupos deixarem de ser fixos.
2. **Tabela `category_groups` no banco + tags com exclusão lógica:** cria entidade relacional de grupos ligada por `group_id`.
   - *Trade-off:* Antecipa grupos configuráveis por escritório, mas adiciona tabela, joins e UUIDs extras para algo explicitamente definido como 2 valores fixos.
3. **Enum de grupos + tags com exclusão física:** apagar tag remove o vínculo nos produtos (`on delete cascade`).
   - *Trade-off:* Menos código de restauração/remoção, mas altera retroativamente listas já enviadas a clientes, contrariando o cuidado já adotado em categorias.

## Comportamento decidido

### Grupos e Categorias iniciais

Dois grupos fixos, exibidos sempre nesta ordem: **Civil** (`CIVIL`) e **Ambientação** (`AMBIENTACAO`).

**Civil (14 categorias iniciais):**
Pedras, Louças e metais, Vidros e espelhos, Esquadrias, Pisos, revestimentos e rodapés, Elétrica, Hidráulica, Luminotécnica, **Climatização**, Acessibilidade, Forros, Acústica, Tintas e texturas, Outros.

**Ambientação (8 categorias iniciais):**
Marcenaria, Mobiliário solto, Eletrodomésticos, Equipamentos, **Iluminação decorativa**, Adornos, Têxteis, Outros.

Dentro de cada grupo, as categorias aparecem sempre em ordem alfabética pt-BR (`Collator.PRIMARY` na API, `localeCompare('pt-BR', { sensitivity: 'base' })` na UI); "Outros" segue a ordem alfabética normal, como hoje.

### Tags iniciais

4 tags pré-criadas para todo escritório: **Material**, **Insumo**, **Frete** e **Mão de obra** (sem texto entre parênteses; exibidas em ordem alfabética pt-BR).

- Um produto pode ter **0, 1 ou várias tags** (campo opcional; produtos existentes começam sem tags).
- Gestão pelo escritório (só admin) em `/escritorio`: criar, renomear e apagar logicamente (`deleted_at`).
- Apagar uma tag mantém a tag nos produtos que já a tinham, mas ela some das opções de novos produtos e dos filtros.

## Design

### Dados e Migração Flyway (`V14__add_category_groups_and_product_tags.sql`)

#### 1. Grupos em `product_categories`
- Adiciona `category_group varchar(20)` em `product_categories`.
- Backfill para registros existentes:
  - `'CIVIL'` onde `name_key in ('pedras', 'loucas e metais', 'vidros e espelhos', 'esquadrias', 'pisos, revestimentos e rodapes', 'eletrica', 'hidraulica', 'luminotecnica', 'climatizacao', 'acessibilidade', 'forros', 'acustica', 'tintas e texturas')`.
  - `'AMBIENTACAO'` para todos os demais registros onde `category_group is null` (cobre as 6 categorias padrão de Ambientação, o `Outros` existente e eventuais categorias customizadas já criadas antes da migração). *(Decisão do agente — confirmada no brainstorming)*
- Torna `category_group not null` com `constraint ck_product_categories_group check (category_group in ('CIVIL', 'AMBIENTACAO'))`.
- Substitui `uk_product_categories_office_key` por `constraint uk_product_categories_office_group_key unique (office_id, category_group, name_key)`.
- Insere as novas categorias padrão para todos os escritórios existentes com `on conflict (office_id, category_group, name_key) do nothing`:
  - `('CIVIL', 'Climatização', 'climatizacao')`
  - `('CIVIL', 'Outros', 'outros')`
  - `('AMBIENTACAO', 'Iluminação decorativa', 'iluminacao decorativa')`
  - `('AMBIENTACAO', 'Outros', 'outros')`
- Atualiza `seed_product_categories(p_office uuid)` (`create or replace function`) com as 22 categorias e seus respectivos `category_group`. O trigger existente `trg_offices_seed_product_categories` passa automaticamente a semear novos escritórios (inclusive `api/ops/provision-admin.sql` e testes).

#### 2. Tags (`product_tags` e `product_tag_assignments`)
- Nova tabela `product_tags`:
  - `id uuid primary key`
  - `office_id uuid not null references offices (id) on delete cascade`
  - `name varchar(60) not null`
  - `name_key varchar(60) not null` (mesma normalização de `ProductCategory.keyOf`: sem acentos, minúsculas, espaços colapsados)
  - `deleted_at timestamptz`
  - `created_at timestamptz not null`
  - `updated_at timestamptz not null`
  - `constraint uk_product_tags_office_key unique (office_id, name_key)`
- Nova tabela `product_tag_assignments`:
  - `product_id uuid not null references products (id) on delete cascade`
  - `tag_id uuid not null references product_tags (id)` (sem cascade delete para proteger contra remoção física acidental, espelhando `products.category_id`)
  - `primary key (product_id, tag_id)`
  - índice `ix_product_tag_assignments_tag_id on product_tag_assignments (tag_id)`
- Função `seed_product_tags(p_office uuid)` inserindo `Material`, `Insumo`, `Frete` e `Mão de obra` (`on conflict (office_id, name_key) do nothing`), executada para todos os escritórios existentes e ligada ao novo trigger `trg_offices_seed_product_tags` (`after insert on offices`).

### API (Java / Spring Boot)

#### Enums e Entidades
- `CategoryGroup` enum: `CIVIL`, `AMBIENTACAO`.
- `ProductCategory`: adiciona `@Column(name = "category_group", nullable = false) @Enumerated(EnumType.STRING) private CategoryGroup group;` (imutável após criação).
  - Nota de compatibilidade com código/testes existentes: `ProductCategoryRepository.findByOfficeIdAndNameKey` passa a `findByOfficeIdAndGroupAndNameKey(UUID officeId, CategoryGroup group, String nameKey)` porque `Outros` existe nos dois grupos. Helpers de teste que hoje buscam `"Outros"` apenas pelo nome (como `ApiIntegrationTest.categoryId`) também precisarão informar o grupo.
- `ProductTag`: espelha `ProductCategory` (`NAME_MAX_LENGTH = 60`, `keyOf(name)`, `rename`, `delete`, `restore`, `isDeleted`).
- `Product`: adiciona `@ManyToMany(fetch = FetchType.LAZY)` com `@JoinTable(name = "product_tag_assignments", joinColumns = @JoinColumn(name = "product_id"), inverseJoinColumns = @JoinColumn(name = "tag_id"))` para `Set<ProductTag> tags` (ou `List<ProductTag>`, mantendo `default_batch_fetch_size` para carregamento em lote sem N+1). Atualiza construtor e `update(...)` para receber a coleção de tags.

#### Endpoints e Contratos JSON

**Categorias (`/api/office/categories`, somente `ADMIN`):**
- `GET /api/office/categories` → `List<ProductCategoryResponse>`
  - `ProductCategoryResponse(UUID id, CategoryGroup group, String name, long productCount)`
  - Ordenação: `CIVIL` antes de `AMBIENTACAO`; dentro de cada grupo, alfabética pt-BR (`Collator.PRIMARY`).
- `POST /api/office/categories`
  - Request `CreateProductCategoryRequest(@NotNull(message = ErrorMessages.CATEGORY_GROUP_REQUIRED) CategoryGroup group, @NotBlank(message = ErrorMessages.CATEGORY_NAME_REQUIRED) @Size(max = 60, message = ErrorMessages.CATEGORY_NAME_TOO_LONG) String name)`
  - Trava `officeRepository.lockById(officeId)`, busca por `(officeId, group, nameKey)`: cria se não existe, restaura se apagada (mantendo produtos), lança `409 Conflict` no campo `name` (`ErrorMessages.CATEGORY_NAME_IN_USE`) se ativa no mesmo grupo.
- `PUT /api/office/categories/{id}`
  - Request `ProductCategoryRenameRequest(@NotBlank(...) @Size(max = 60, ...) String name)` — renomeia mantendo o grupo original; verifica unicidade em `(officeId, category.getGroup(), nameKey)`. Outro escritório ou apagada responde `404`.
- `DELETE /api/office/categories/{id}` — inalterado (soft delete, `204`).

**Tags (`/api/office/tags`, somente `ADMIN`, coberto por `/api/**` em `SecurityConfig`):**
- `GET /api/office/tags` → `List<ProductTagResponse>`
  - `ProductTagResponse(UUID id, String name, long productCount)` (somente ativas, ordenadas em pt-BR; `productCount` conta produtos distintos vinculados em `product_tag_assignments`).
- `POST /api/office/tags`
  - Request `ProductTagRequest(@NotBlank(message = ErrorMessages.TAG_NAME_REQUIRED) @Size(max = 60, message = ErrorMessages.TAG_NAME_TOO_LONG) String name)`
  - Trava o escritório, busca por `(officeId, nameKey)`: cria se não existe, restaura se apagada (preservando os vínculos com produtos), lança `409 Conflict` no campo `name` (`ErrorMessages.TAG_NAME_IN_USE`) se ativa.
- `PUT /api/office/tags/{id}`
  - Trava o escritório + tag ativa (`404` se inexistente/apagada/outro escritório), verifica conflito de `nameKey` com outra tag do escritório (ativa ou apagada), renomeia e retorna `ProductTagResponse`.
- `DELETE /api/office/tags/{id}`
  - Soft delete (`deleted_at = Instant.now(clock)`), retorna `204`.

**Produtos e Listas:**
- `ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted)` (usado em `ProductResponse` e `ClientListDetailResponse.ClientProduct`).
- `ProductTagRef(UUID id, String name, boolean deleted)`.
- `ProductRequest`:
  - Adiciona `List<@NotNull UUID> tagIds` (opcional; `null` vira `List.of()`; IDs repetidos são deduplicados preservando ordem no construtor compacto; limite máximo `Product.MAX_TAGS = 20` ou sem repetição). *(Decisão do agente: deduplicar IDs repetidos e validar limite razoável para evitar abuso)*
- Regras de tags em `ProductService`:
  - Ao **criar**: todos os `tagIds` precisam existir no escritório e estar ativos (`deletedAt is null`), caso contrário `400` no campo `tagIds` (`ErrorMessages.TAG_NOT_IN_OFFICE`).
  - Ao **atualizar**: manter tags já associadas ao produto é sempre permitido mesmo se estiverem apagadas (igual a `categoryFor`); adicionar qualquer tag nova exige que ela pertença ao escritório e esteja ativa. Desmarcar uma tag apagada remove o vínculo normalmente.
  - Alterar categoria ou tags não altera o estado de `storeSync`.
- `ProductResponse` e `ClientListDetailResponse.ClientProduct`:
  - Adicionam `List<ProductTagRef> tags`, sempre ordenadas em pt-BR (`Collator.PRIMARY`).

#### Mensagens de validação (alinhadas entre `ErrorMessages.java` e `ui/nextjs/lib/validation.js`)
- `CATEGORY_GROUP_REQUIRED`: `"Escolha um grupo."`
- `CATEGORY_NAME_IN_USE`: `"Já existe uma categoria com esse nome neste grupo."` *(atualizada para refletir unicidade por grupo)*
- `TAG_NAME_REQUIRED`: `"Informe o nome da tag."`
- `TAG_NAME_TOO_LONG`: `"Use até 60 caracteres."`
- `TAG_NAME_IN_USE`: `"Já existe uma tag com esse nome."`
- `TAG_NOT_IN_OFFICE`: `"Escolha apenas tags do escritório."`

### Interface (`ui/nextjs/`)

#### 1. Página `/escritorio` (`app/(app)/(admin)/escritorio/page.js`)
- Busca em paralelo `/api/office`, `/api/office/categories` e `/api/office/tags`.
- **`CategoryManager`:**
  - Mantém o card **Categorias**, agora dividido em duas subseções fixas na ordem: **Civil** e **Ambientação** (sem botões de editar/apagar para os grupos).
  - Cada subseção lista suas categorias ativas (ordem pt-BR, contagem de produtos, `Renomear` inline e `Apagar` com `useConfirm`) e traz seu próprio formulário de inclusão (`Nova categoria` + `Adicionar`) vinculado àquele grupo (com IDs de input distintos, ex.: `new-category-CIVIL-name` e `new-category-AMBIENTACAO-name`).
- **`TagManager` (novo componente):**
  - Card **Tags** abaixo de Categorias, com descrição explicando o uso para equipe e cliente.
  - Lista de tags ativas em ordem pt-BR com contagem de produtos, `Renomear` inline e `Apagar` com `useConfirm` (`"Apagar a tag Frete? 5 produtos continuam com ela, mas ela some dos filtros."`, omitindo a segunda frase se contagem for 0).
  - Formulário `Nova tag` + `Adicionar` usando `useApiForm`.
- Server Actions em `components/escritorio/actions.js`: `createCategory({ group, name })` (validando `group` em `['CIVIL', 'AMBIENTACAO']`), `renameCategory(id, { name })`, `deleteCategory(id)`, `createTag({ name })`, `renameTag(id, { name })`, `deleteTag(id)`.

#### 2. Formulário de Produto (`ProductForm.js`, páginas `novo` e `editar`)
- As páginas server carregam `/api/office/categories` e `/api/office/tags` em paralelo com `getList(...)`.
- **Grupo → Categoria:**
  - `Select` obrigatório **Grupo** (`Civil`, `Ambientação`, placeholder `"Selecione"`). Começa vazio em produto novo e preenchido com `product.category.group` na edição.
  - `Select` obrigatório **Categoria** (placeholder `"Escolha um grupo primeiro"` quando nenhum grupo está escolhido e `disabled`; quando um grupo está escolhido, placeholder `"Selecione"` e apenas categorias ativas daquele grupo).
  - Trocar o **Grupo** limpa `categoryId` para `''`.
  - Na edição de produto com categoria removida (`product.category.deleted`): enquanto o grupo selecionado for `product.category.group`, inclui `{ value: product.category.id, label: "${product.category.name} (removida)" }`.
- **Tags:**
  - `Field` opcional (`label="Tags" optional`) com checkboxes acessíveis para cada tag ativa do escritório em ordem pt-BR (estilizados como chips/etiquetas selecionáveis com tokens de `app.css`).
  - Na edição de produto que possui tags apagadas (`deleted: true`): inclui essas tags marcadas com sufixo `" (removida)"`, permitindo manter ou desmarcar.
  - Payload de `saveProduct` inclui `tagIds`.

#### 3. Telas de Lista (`ShoppingList.js`, `RoomTable.js`, `ClientView.js`, `ClientShoppingList.js`)
- **Exibição no item** (nas 3 visualizações: edição admin, prévia "Ver como perfil" e tela `/minhas-listas/[id]`):
  - Sob o nome (`.ro-cat`): exibe `Grupo · Categoria` (ex.: `Ambientação · Marcenaria`, `Civil · Pedras`).
  - Tags do item: quando houver tags, exibe lista de etiquetas discretas (`ul`/`span` estilizado com tokens CSS existentes, sem cores hardcoded) logo abaixo da classificação. Tags apagadas que ainda estão no item continuam visíveis no item.
- **Filtros na `listbar`** (em `ShoppingList.js` e `ClientShoppingList.js`):
  - **Grupo** (`Select`, label `"Grupo"`, placeholder `"Todos os grupos"`): opções derivadas dos produtos da lista (independente do status), na ordem fixa `Civil`, `Ambientação` (inclui o grupo mesmo que a categoria do produto tenha sido apagada).
  - **Categoria** (`Select`, label `"Categoria"`, placeholder `"Todas as categorias"`): categorias ativas presentes nos produtos da lista; quando um **Grupo** está selecionado, exibe apenas categorias ativas daquele grupo. Quando nenhum grupo está selecionado e duas categorias ativas têm o mesmo nome normalizado (como `Outros` em ambos os grupos), os rótulos são diferenciados como `${name} (${groupLabel})` (ex.: `Outros (Civil)`, `Outros (Ambientação)`), mantendo `Civil` antes de `Ambientação`. Trocar o grupo limpa a categoria selecionada se ela não pertencer ao novo grupo.
  - **Tag** (`Select`, label `"Tag"`, placeholder `"Todas as tags"`): tags ativas presentes em ao menos um produto da lista (independente do status, ordem pt-BR). Exibido apenas quando há ao menos 1 tag ativa presente na lista. *(Decisão do agente)*
  - Combinação com **E lógico** entre Status, Grupo, Categoria e Tag.
  - Seleção de impressão continua preservada entre mudanças de filtro.
  - Mensagem quando filtros combinados não encontram itens: `"Nenhum item encontrado com esses filtros."` quando grupo, categoria ou tag estiverem ativos (mantendo as mensagens atuais quando só o filtro de status estiver ativo).

## Testes esperados

- **API (`api/src/test`):**
  - Migração V14: escritórios novos recebem as 22 categorias (14 Civil + 8 Ambientação) e 4 tags; migração de dados existentes distribui as 18 categorias nos grupos corretos, mantém `Outros` anterior e categorias customizadas em `AMBIENTACAO`, adiciona `Climatização` e `Outros` em `CIVIL` e `Iluminação decorativa` em `AMBIENTACAO`, e semeia as 4 tags sem perder produtos existentes.
  - Categorias: `GET` ordenado por grupo (`CIVIL` → `AMBIENTACAO`) e pt-BR; `POST` exige `group` válido; unicidade por `(office, group, nameKey)` permitindo nomes iguais entre Civil e Ambientação (como `Outros`); reativação de apagada no mesmo grupo; `PUT` renomeia mantendo o grupo e valida conflito só no mesmo grupo; outro escritório → 404; cliente → 403.
  - Tags: CRUD completo (`/api/office/tags`), ordem pt-BR, `productCount`, duplicado ativo → 409, reativação ao recriar apagada preservando vínculos, renomear para apagada → 409, soft delete → some do `GET` mas fica no produto, outro escritório → 404, cliente → 403.
  - Produtos e listas do cliente: criar produto sem `tagIds` (vazio), criar com múltiplas tags, criar com tag apagada ou de outro escritório → 400, editar mantendo tag apagada passa, editar adicionando tag apagada falha, editar removendo tag apagada passa; `ProductResponse` e `ClientListDetailResponse` retornam `category.group` e `tags` ordenadas em pt-BR.
- **UI (`ui/nextjs`):**
  - `CategoryManager`: exibe subseções Civil e Ambientação, adiciona categoria em cada grupo, renomeia e apaga.
  - `TagManager`: lista, adiciona, renomeia, apaga com confirmação e contagem, trata erros.
  - `ProductForm`: grupo obrigatório, categoria desabilitada antes de escolher grupo, filtra categorias pelo grupo, limpar categoria ao trocar grupo, edição pré-preenche grupo/categoria/tags, categoria e tag `(removida)`, envia `tagIds`, alterar classificação não desliga `storeSync`.
  - `ShoppingList`, `RoomTable`, `ClientView`, `ClientShoppingList` e helper de filtros: exibição de `Grupo · Categoria` e tags, filtros de Grupo/Categoria/Tag (grupo restringindo categorias, reset da categoria ao trocar grupo, omissão do filtro de Tag quando não há tags ativas na lista, combinação com status, estado vazio).

## Decisões tomadas pelo agente (para validação na leitura)

1. Categorias não mudam de grupo após criadas (`PUT` apenas renomeia dentro do mesmo grupo).
2. `PrintSheet` não é alterado (continua sem grupo, categoria ou tags).
3. O filtro de Tag nas listas só aparece quando ao menos um item da lista possui uma tag ativa, evitando dropdown vazio em listas antigas.
4. `tagIds` repetidos no payload de produto são deduplicados no backend, com limite máximo de 20 tags por produto (`Product.MAX_TAGS = 20`).
5. Na migração, `Outros` já existente e eventuais categorias customizadas ficam em `AMBIENTACAO`, e um novo `Outros` é criado em `CIVIL`.
6. No filtro de **Categoria** das listas (sem grupo selecionado), categorias ativas com o mesmo nome nos dois grupos (como `Outros`) aparecem diferenciadas como `Outros (Civil)` e `Outros (Ambientação)`, sem alterar o componente `Select`.

## Deixado para o builder

- Nomes exatos dos novos arquivos/módulos de filtro na UI (ex.: evoluir `lib/category-filter.js` ou criar `lib/list-filters.js`) e do componente `TagManager`.
- Estilo CSS dos chips de tags nas telas de lista e no `ProductForm`, usando apenas variáveis existentes em `app.css` e comentários `/* novo */` em `lista.css`.
- Ordem de execução das tarefas no plano de implementação.
