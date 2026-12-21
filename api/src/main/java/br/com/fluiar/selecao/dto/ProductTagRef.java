package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.ProductTag;
import java.util.UUID;

/** A product keeps its tags after the office deletes them, so the response says whether each tag is deleted. */
public record ProductTagRef(UUID id, String name, boolean deleted) {

    public static ProductTagRef of(ProductTag tag) {
        return new ProductTagRef(tag.getId(), tag.getName(), tag.isDeleted());
    }
}
