package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.ProductTag;
import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** A product keeps its tags after the office deletes them, so the response says whether each tag is deleted. */
public record ProductTagRef(UUID id, String name, boolean deleted) {

    public static ProductTagRef of(ProductTag tag) {
        return new ProductTagRef(tag.getId(), tag.getName(), tag.isDeleted());
    }

    public static List<ProductTagRef> sortedOf(Collection<ProductTag> tags) {
        if (tags.isEmpty()) {
            return List.of();
        }
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        return tags.stream()
                .map(ProductTagRef::of)
                .sorted(Comparator.comparing(ProductTagRef::name, collator))
                .toList();
    }
}
