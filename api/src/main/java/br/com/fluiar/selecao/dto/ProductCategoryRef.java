package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.CategoryGroup;
import br.com.fluiar.selecao.model.ProductCategory;
import java.util.UUID;

/** A product keeps its category after the office deletes it, so the response says whether it is deleted. */
public record ProductCategoryRef(UUID id, CategoryGroup group, String name, boolean deleted, int displayOrder) {

    public static ProductCategoryRef of(ProductCategory category) {
        return new ProductCategoryRef(category.getId(), category.getGroup(), category.getName(),
                category.isDeleted(), category.getDisplayOrder());
    }
}
