import { Select } from '../ui/Fields';

export const filteredEmptyText = (hasActiveFilter, filter) => {
  if (hasActiveFilter) return 'Nenhum item encontrado com esses filtros.';
  return filter === 'done' ? 'Nenhum item comprado ainda.' : 'Todos os itens já foram comprados.';
};

export default function ListFilterSelects({ filters }) {
  return (
    <>
      <Select id="group-filter" label="Grupo" placeholder="Todos os grupos"
        value={filters.group} onChange={(event) => filters.setGroup(event.target.value)} options={filters.groups} />
      <Select id="category-filter" label="Categoria" placeholder="Todas as categorias"
        value={filters.categoryId} onChange={(event) => filters.setCategoryId(event.target.value)} options={filters.categories} />
      {filters.tags.length > 0 && (
        <Select id="tag-filter" label="Tag" placeholder="Todas as tags"
          value={filters.tagId} onChange={(event) => filters.setTagId(event.target.value)} options={filters.tags} />
      )}
    </>
  );
}
