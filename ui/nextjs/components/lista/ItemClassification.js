import { formatCategoryLabel } from '@/lib/category-groups';

/** @param {{ category: { group: string, name: string }, tags?: { id: string, name: string }[] }} props */
export default function ItemClassification({ category, tags }) {
  const itemTags = tags ?? [];
  return (
    <>
      <span className="ro-cat">{formatCategoryLabel(category)}</span>
      {itemTags.length > 0 && (
        <ul className="ro-tags" aria-label="Tags">
          {itemTags.map((tag) => <li className="ro-tag" key={tag.id}>{tag.name}</li>)}
        </ul>
      )}
    </>
  );
}
