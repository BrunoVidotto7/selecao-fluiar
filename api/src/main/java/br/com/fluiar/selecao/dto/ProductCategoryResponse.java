package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.CategoryGroup;
import java.util.UUID;

public record ProductCategoryResponse(UUID id, CategoryGroup group, String name, long productCount) {
}
