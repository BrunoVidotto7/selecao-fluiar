# Categorias de produto — design

Data: 2026-11-05

## Intenção

Listas de compras ficam grandes e misturam marcenaria, luminárias, louças, tecidos etc. em vários ambientes.
A arquiteta e o cliente precisam enxergar rapidamente "só a iluminação" (ou só pedras, só têxteis…) da lista
inteira. Para isso todo produto passa a ter uma categoria obrigatória, e as telas de itens ganham um filtro por
categoria. O escritório controla o próprio catálogo de categorias.

Junto vai um ajuste separado e pequeno: a rota do cliente `/my-lists` passa a ser `/minhas-listas`, e a regra de
idioma dos docs muda para "rotas da UI e textos em português; só o código em inglês".

## Objetivos

1. Todo produto tem exatamente uma categoria; criar ou editar produto sem categoria é erro de validação.
2. Filtro por categoria nas duas telas de itens: admin (`/listas/[id]`) e cliente (`/minhas-listas/[id]`).
3. Categorias iniciais (19) já existem para todo escritório, exibidas sempre em ordem alfabética.
4. Só admin cria, renomeia e apaga categorias, numa seção dentro da página Escritório (`/escritorio`).
5. Renomear `/my-lists` → `/minhas-listas` e atualizar a regra de idioma nos docs.

## Não-objetivos

- Subcategorias, ícones, cores ou ordenação manual de categorias.
- Filtro por categoria em outras telas (dashboard, lista de listas, gestão de ambientes, formulário de produto).
- Persistir o filtro escolhido entre visitas (é estado local, como o filtro de status atual).
- Renomear outras rotas em inglês (`/invitation`, `/l/[shareToken]`) ou endpoints da API.
- Categoria sugerida automaticamente na importação de produto de loja.

## Anti-objetivos (seria falha mesmo funcionando)

- Apagar uma categoria fazer produtos sumirem, perderem a categoria ou ficarem impossíveis de editar.
- Um escritório ver ou usar categorias de outro.
- Cliente ver ou acessar a gestão de categorias.
- O filtro oferecer categorias que não têm nenhum produto na lista.
- Ordem "alfabética" que coloca "Acústica" depois de "Têxteis" ou separa maiúsculas/minúsculas.

## Categorias iniciais

Marcenaria, Mobiliário solto, Pedras, Louças e metais, Vidros e espelhos, Esquadrias, Pisos, revestimentos e
rodapés, Eletrodomésticos, Equipamentos, Luminotécnica, Elétrica, Hidráulica, Adornos, Acessibilidade, Têxteis,
Forros, Acústica, Tintas e texturas, Outros.

São 19 nomes; "Pisos, revestimentos e rodapés" é um único nome (a vírgula faz parte dele). Exibidas em ordem
alfabética; "Outros" entra na ordem normal, não fixo no fim.

## Comportamento decidido pelo usuário

- As 19 categorias pré-existem; ordem alfabética na UI.
- Categoria é obrigatória ao criar produto, inclusive o vindo de importação de loja (a importação só faz preview;
  o produto é criado pelo formulário normal, que exige a categoria).
- Produtos já existentes no banco recebem "Outros" na migração.
- Filtro nas duas telas que já mostram os itens (admin e cliente), não na tela de ambientes.
- Só admins criam categorias, pela UI; também podem renomear e apagar (inclusive as iniciais).
- Apagar é lógico: coluna `deleted_at` (timestamp) na tabela. O produto mantém a categoria apagada, mas ela não
  aparece mais nos filtros.
- A gestão fica dentro da página Escritório.
- `/my-lists` vira `/minhas-listas`; docs passam a dizer que só o código é em inglês.

## Design

### Dados (Flyway `V10__add_product_categories.sql`)

- Nova tabela `product_categories`: `id uuid pk`, `office_id uuid not null fk offices`, `name varchar(60) not null`,
  `name_key varchar(60) not null`, `deleted_at timestamptz null`, `created_at`, `updated_at`.
  - `name_key` = nome normalizado (trim, espaços colapsados, minúsculas, sem acentos), calculado em Java.
  - Único `(office_id, name_key)` — vale para ativas e apagadas (ver "Recriar" abaixo).
  - Único `(id, office_id)` para permitir FK composta.
- `products.category_id uuid not null`, com garantia de que a categoria é do mesmo escritório do produto.
  Se `products` não tem `office_id` próprio, a garantia fica no service (carregar a categoria por
  `findByIdAndOfficeId`); o builder escolhe entre FK composta (se viável no esquema atual) ou checagem no service.
- A migração: cria a tabela; insere as 19 para cada escritório existente; adiciona `category_id` nulo; preenche com
  a categoria "Outros" do escritório de cada produto; torna `not null`; índice em `products(category_id)`.
- Escritórios novos: `api/ops/provision-admin.sql` insere as 19 categorias para o escritório (idempotente,
  `on conflict do nothing`). A lista fica duplicada entre V10 e o script — aceitável; comentar nos dois.

### Regras (service)

- Nome: obrigatório, até 60 caracteres, normalizado com `Inputs.text`.
- Duplicado (mesmo `name_key` no escritório):
  - com uma categoria **ativa** → erro de validação no campo `name`: "Já existe uma categoria com esse nome.";
  - ao **criar** com o nome de uma categoria **apagada** → reativa essa categoria (limpa `deleted_at`, adota a
    grafia nova). Os produtos antigos voltam a ser filtráveis por ela. Resposta igual à de criação.
  - ao **renomear** para o nome de uma categoria apagada → mesmo erro de duplicado (simples; decisão do Claude).
- Renomear altera o nome em todos os produtos (é a mesma linha).
- Apagar: preenche `deleted_at` com o `Clock` injetado. Idempotente na prática (apagar de novo → 404, pois só ativas
  são encontráveis para escrita).
- Criar/editar produto: `categoryId` obrigatório e deve ser categoria **ativa** do escritório — exceto ao editar um
  produto que já está numa categoria apagada e manter a mesma `categoryId` (permitido).
- `categoryId` de outro escritório, inexistente ou apagada (fora a exceção acima) → 400 com erro no campo
  `categoryId`, seguindo o precedente de `roomOfList` em `ProductService` para `roomId`.
- Ordenação: alfabética pt-BR, ignorando caixa e acentos (`java.text.Collator` pt-BR, força PRIMARY/SECONDARY) —
  aplicada na API, para que UI e testes recebam a ordem pronta.

### API (mudança de contrato — aprovada com este documento)

Todos sob `ADMIN`, escopo `@CurrentOfficeId`:

- `GET /api/office/categories` → categorias ativas ordenadas: `[{ id, name, productCount }]`.
  `productCount` = produtos do escritório nessa categoria (usado no aviso de apagar).
- `POST /api/office/categories` `{ name }` → 201 `{ id, name, productCount }`.
- `PUT /api/office/categories/{id}` `{ name }` → 200.
- `DELETE /api/office/categories/{id}` → 204.

Produtos:

- `ProductRequest` ganha `categoryId` (`@NotNull`, mensagem `CATEGORY_REQUIRED`).
- `ProductResponse` e o produto em `ListDetailResponse` ganham `category: { id, name, deleted }`.
- `ClientListDetailResponse.ClientProduct` ganha `category: { id, name, deleted }` (categoria não é dado sensível).

Novas mensagens (duplicadas em `ErrorMessages.java`/`ValidationMessages.properties` e `ui/nextjs/lib/validation.js`):

- `CATEGORY_REQUIRED`: "Escolha uma categoria."
- nome obrigatório: "Informe o nome da categoria."
- nome longo: "Use até 60 caracteres."
- duplicado: "Já existe uma categoria com esse nome."

### UI

**Formulário de produto** (`components/produtos/ProductForm.js`, novo e editar):
- Campo obrigatório "Categoria" (select) com as categorias ativas em ordem, vindas de `GET /api/office/categories`
  carregado pela página (Server Component).
- Sem valor padrão no produto novo (força escolha consciente). Decisão do Claude.
- Editando produto com categoria apagada: a opção atual aparece como "Pedras (removida)" selecionada; pode salvar
  sem trocar.
- Fluxo de importação: após o preview preencher o formulário, a categoria continua em branco e obrigatória.

**Filtro nas telas de itens** (`components/lista/ShoppingList.js` e `components/client-shopping/ClientShoppingList.js`):
- Select "Categoria" na `listbar`, ao lado de "Mostrar itens".
- Opções: "Todas as categorias" + categorias **ativas que têm ao menos um produto na lista**, em ordem alfabética
  pt-BR (derivadas dos produtos recebidos; a ordenação na UI usa `localeCompare('pt-BR', { sensitivity: 'base' })`).
- As opções vêm de **todos** os produtos da lista, independentemente do status selecionado, para que o seletor não
  mude ao trocar o status (decisão do Claude).
- Combina com o filtro de status (E lógico). Trocar o status mantém a categoria escolhida. Ambientes sem itens que
  passem nos dois filtros ficam ocultos, como hoje. Se nada passar, aparece "Nenhum item desta categoria com esse
  status." (com categoria escolhida) ou as mensagens atuais (só status).
- Produtos de categoria apagada aparecem normalmente em "Todas as categorias"; não há opção para filtrá-los.
- No admin, o filtro existe no modo edição (onde já está o filtro de status); a "Visão do cliente" segue sem filtros.
  Decisão do Claude, por consistência com o filtro atual.
- Se a categoria selecionada deixar de existir na lista após um refresh, volta para "Todas as categorias".
- Cada linha de produto mostra a categoria discretamente (texto pequeno sob o nome), nas duas telas.
- O link compartilhado `/l/[shareToken]` só redireciona para a tela do cliente/admin; herda o filtro sem trabalho
  extra.

**Seção Categorias em `/escritorio`** (novo componente, ex. `components/escritorio/CategoryManager.js`, renderizado
pela página junto de `OfficeManager`):
- Título "Categorias", lista em ordem alfabética com o nome e a contagem de produtos.
- Formulário de adicionar (campo "Nova categoria" + botão "Adicionar"), via `useApiForm`/`Fields.js`.
- Por linha: "Renomear" (edição inline com salvar/cancelar) e "Apagar".
- Apagar usa `useConfirm()`: "Apagar a categoria Pedras? 12 produtos continuam com ela, mas ela some dos filtros."
  (sem a frase dos produtos quando a contagem é 0).
- Toasts de sucesso; erros de campo sob o campo.
- Só admins chegam a `/escritorio` (já está em `(admin)`).

### Rota `/minhas-listas`

- Mover `app/(app)/my-lists/` para `app/(app)/minhas-listas/` (inclui `[id]`), e atualizar todas as referências:
  `AppShell`, `auth-routing`, `revalidate.server`, `ClientLists`, `ClientShoppingList`, `InvitationForm`,
  `/l/[shareToken]`, testes, `README.md`, `ui/AGENTS.md`.
- Sem redirect de `/my-lists` (KISS; decisão do Claude — se houver links antigos em uso, adicionar um redirect
  permanente em `next.config`).

### Regra de idioma nos docs

Atualizar `CLAUDE.md`, `AGENTS.md`, `ui/AGENTS.md`, `api/AGENTS.md`, `.github/copilot-instructions.md`:
"Textos para o usuário e rotas da UI em português do Brasil. Só o código é em inglês: identificadores, props,
nomes de teste, comentários, endpoints da API e campos JSON." Remover as menções a "legacy UI route names are kept"
e "new route folders are English". (Os docs seguem escritos em inglês; muda só a regra.)

## Testes esperados

- API: CRUD de categorias (ordem pt-BR, duplicado ativo, reativação ao recriar apagada, renomear para apagada,
  apagar → some do GET, produto continua com ela), "outro escritório → 404" em PUT/DELETE e ao usar `categoryId`
  alheio no produto, cliente → 403/404 nos endpoints de categoria (seguir padrão existente para rotas admin),
  produto sem categoria → 400, produto com categoria apagada: criar falha, editar mantendo passa, editar trocando para
  apagada falha; migração deixa produtos antigos em "Outros"; DTO do cliente traz a categoria.
- UI: filtro nas duas telas (opções só com categorias presentes e ativas, ordem, combinação com status, vazio),
  formulário (obrigatório, "(removida)"), `CategoryManager` (adicionar, renomear, apagar com confirmação e contagem,
  erros), rotas `/minhas-listas`.

## Deixado para o builder

- FK composta vs. checagem no service para escritório da categoria.
- Nomes exatos de classes/arquivos, desde que sigam o padrão `Client*`.
- Layout exato do select e da linha de categoria, dentro das variáveis de CSS existentes.
- Ordem de execução das partes (sugestão: rota/docs primeiro, isolado; depois API; depois UI).
