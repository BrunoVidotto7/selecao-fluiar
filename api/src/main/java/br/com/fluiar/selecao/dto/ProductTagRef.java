package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.ProductTag;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** A product keeps its tags after the office deletes them, so the response says whether each tag is deleted. */
public record ProductTagRef(UUID id, String name, boolean deleted, int displayOrder) {

    public static ProductTagRef of(ProductTag tag) {
        return new ProductTagRef(tag.getId(), tag.getName(), tag.isDeleted(), tag.getDisplayOrder());
    }

    public static List<ProductTagRef> sortedOf(Collection<ProductTag> tags) {
        if (tags.isEmpty()) {
            return List.of();
        }
        return tags.stream()
                .sorted(ProductTag.displayComparator())
                .map(ProductTagRef::of)
                .toList();
    }
}
