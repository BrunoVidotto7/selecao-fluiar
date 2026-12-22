# Ordenação de categorias, tags e itens na lista e reset de filtros — design

Data: 2026-12-22

## Intenção

Após os primeiros testes reais de grupos de categorias e tags, a dona do projeto identificou ajustes necessários para a visualização ficar intuitiva tanto para a equipe quanto para o cliente:

1. Voltar o filtro de **Grupo** para "Todos os grupos" deve limpar automaticamente a **Categoria** selecionada para zerar a navegação hierárquica.
2. **Tags** devem seguir a ordem de apresentação definida por ela (`Material → Insumo → Frete → Mão de obra`), em vez de ordem alfabética.
3. **Categorias** devem seguir a sequência lógica de obra/ambientação (com `"Tintas e texturas"` renomeada para `"Pinturas e texturas"` e `"Outros"` por último) em todo o sistema.
4. **Itens dentro de cada ambiente** devem ser ordenados automaticamente por Grupo (**Civil** antes de **Ambientação**) e por Categoria, mantendo itens da mesma classificação sempre juntos em vez de misturados pela ordem de inserção.

## Objetivos

1. Renomear `"Tintas e texturas"` para `"Pinturas e texturas"` nos escritórios existentes (sem conflitar se já existir) e no seed de novos escritórios.
2. Persistir e aplicar a ordem fixa de categorias em todo o sistema (`/escritorio`, cadastro/edição de produto, filtros de lista e itens de cada ambiente):
   - **Civil:** Hidráulica, Elétrica, Climatização, Pisos, revestimentos e rodapés, Esquadrias, Forros, Pedras, Louças e metais, Pinturas e texturas, Vidros e espelhos, Luminotécnica, Acústica, Acessibilidade, Outros.
   - **Ambientação:** Marcenaria, Eletrodomésticos, Equipamentos, Iluminação decorativa, Mobiliário solto, Têxteis, Adornos, Outros.
   - Novas categorias criadas pelo escritório ficam em ordem alfabética pt-BR antes de `Outros`.
3. Persistir e aplicar a ordem fixa de tags em todo o sistema (`/escritorio`, cadastro/edição de produto, etiquetas dos itens e filtro de tag):
   - **Tags padrão:** Material, Insumo, Frete, Mão de obra.
   - Novas tags criadas pelo escritório ficam em ordem alfabética pt-BR após as 4 padrão.
4. Ordenar automaticamente os produtos dentro de cada ambiente em `ListDetailResponse` e `ClientListDetailResponse` (cobrindo edição, prévia do perfil, tela do cliente e `PrintSheet`) por: Grupo (`CIVIL` → `AMBIENTACAO`), ordem da Categoria, nome da Categoria (pt-BR) e ordem de criação do produto (`createdAt`, `id`).
5. Limpar automaticamente o filtro de Categoria sempre que o usuário mudar o filtro de Grupo (inclusive ao selecionar "Todos os grupos"), mantendo Status e Tag independentes.

## Não-objetivos

- Reordenação manual de categorias, tags ou produtos via interface ou API.
- Cabeçalhos ou subseções visuais extras por grupo/categoria dentro da tabela do ambiente (os itens continuam na tabela única do ambiente, apenas ordenados).
- Alterar a migração `V14` já aplicada (toda mudança de banco vai na `V15`).

## Anti-objetivos

- Renomear uma categoria ou tag padrão fazer com que ela perca sua posição fixa.
- Divergência entre a ordem exibida em `/escritorio`, no formulário de produto, nos filtros e nos itens do ambiente.
- Quebrar o filtro ou perder a seleção de impressão ao limpar a categoria via troca de grupo.
- Falhar a migração `V15` caso um escritório já tenha criado manualmente `"Pinturas e texturas"` em Civil.

## Restrições

- Trabalho em cima da branch `feat/category-groups-and-tags` (`.worktrees/category-groups-and-tags`), onde `V14` já existe e já foi testada.
- Toda alteração de schema vai em nova migração Flyway `V15__order_categories_tags_and_rename_pinturas.sql`.
- Mudança aditiva de contrato JSON (aprovada): incluir `displayOrder` em `ProductCategoryRef` e `ProductTagRef`.

## Abordagens consideradas

1. **Ordem persistida no banco (`display_order` na `V15`) + ordenação centralizada na API (escolhida):**
   - Adiciona `display_order integer not null default 500` em `product_categories` e `product_tags`.
   - Categorias padrão recebem `1..13` (Civil) e `1..7` (Ambientação), `Outros` recebe `1000`, e categorias customizadas usam o default `500` (ficando antes de `Outros` em ordem alfabética pt-BR).
   - Tags padrão recebem `1..4`, e tags customizadas usam o default `500` (ficando depois das 4 padrão em ordem alfabética pt-BR).
   - A API ordena categorias, tags e `room.products`; `ProductCategoryRef` e `ProductTagRef` expõem `displayOrder` para a UI ordenar os filtros pela mesma fonte de verdade.
   - *Trade-off:* Exige nova coluna na `V15` e o campo aditivo `displayOrder` nos dois refs JSON, mas garante fonte única de verdade, sobrevive a renomeações e prepara o terreno para eventual reordenação manual no futuro.
2. **Mapa fixo por `nameKey` no código (sem coluna no banco):**
   - `V15` faria apenas o rename de `"Tintas e texturas"` e atualização do seed; a ordem viveria em mapas estáticos no Java e no JS.
   - *Trade-off:* Sem alteração de schema ou JSON, mas renomear qualquer categoria/tag padrão quebraria sua posição e duplicar o mapa entre API e UI gera risco de divergência.

## Decisões tomadas

### Banco e Migração (`V15__order_categories_tags_and_rename_pinturas.sql`)
- Renomeia `product_categories` de `category_group = 'CIVIL'` e `name_key = 'tintas e texturas'` para `name = 'Pinturas e texturas'` e `name_key = 'pinturas e texturas'` somente quando o escritório ainda não possui `'pinturas e texturas'` em `CIVIL`.
- Adiciona `display_order integer not null default 500` em `product_categories` e `product_tags`.
- Atualiza `display_order` das 22 categorias padrão e das 4 tags padrão existentes (Civil `1..13` + `Outros = 1000`; Ambientação `1..7` + `Outros = 1000`; Tags `1..4`).
- Atualiza `seed_product_categories(p_office uuid)` e `seed_product_tags(p_office uuid)` com `"Pinturas e texturas"` e todos os `display_order`.

### API
- `ProductCategory` e `ProductTag` ganham o campo imutável `displayOrder` (constantes `CUSTOM_DISPLAY_ORDER = 500`, `OUTROS_DISPLAY_ORDER = 1000`). Renomear ou restaurar uma categoria/tag preserva seu `displayOrder`.
- `ProductCategoryService.list`: ordena por `(group, displayOrder, name pt-BR)` (usando projeção interna ou query ordenada mantendo `ProductCategoryResponse` inalterado).
- `ProductTagService.list` e `ProductTagRef.sortedOf`: ordenam por `(displayOrder, name pt-BR)` (mantendo `ProductTagResponse` inalterado).
- `ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted, int displayOrder)` e `ProductTagRef(UUID id, String name, boolean deleted, int displayOrder)`.
- `RoomResponse.of(Room)` e `ClientListDetailResponse.of(...)`: ordenam `room.getProducts()` por `(category.group, category.displayOrder, category.name pt-BR)` com ordenação estável sobre `@OrderBy("createdAt, id")`, garantindo que itens da mesma categoria preservem a ordem de criação.

### UI (`ui/nextjs/`)
- `lib/category-filter.js`:
  - `useListFilters`: ao chamar `setGroup(nextGroup)`, limpa sempre `selectedCategory` para `''` (inclusive ao escolher `"Todos os grupos"`). Status e Tag permanecem independentes.
  - `categoryOptions(rooms, group)`: ordena por `(groupOrder, displayOrder, name pt-BR)`, mantendo a desambiguação `Outros (Civil)` / `Outros (Ambientação)` quando `group` está vazio.
  - `tagOptions(rooms)`: ordena por `(displayOrder, label pt-BR)`.
- `/escritorio` (`CategoryManager`, `TagManager`), `ProductForm`, `RoomTable`, `ClientView`, `ClientShoppingList` e `PrintSheet` passam a refletir automaticamente a ordem retornada pela API.

## Deixado para o builder

- Nome exato do helper compartilhado de ordenação de produtos/categorias/tags na API (ex.: método estático em `ProductCategory` / `ProductTag` ou utilitário de ordenação).
- Nome exato da projeção interna nas queries `findActiveSummaries` para incluir `displayOrder` sem alterar `ProductCategoryResponse` / `ProductTagResponse`.
- Atualização dos fixtures e testes existentes em `api/` e `ui/nextjs/` mais cobertura de testes para todos os novos comportamentos.
