package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.model.ProductCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProductCategoryRenameRequest(
        @NotBlank(message = ErrorMessages.CATEGORY_NAME_REQUIRED)
        @Size(max = ProductCategory.NAME_MAX_LENGTH, message = ErrorMessages.CATEGORY_NAME_TOO_LONG) String name) {

    public ProductCategoryRenameRequest {
        name = Inputs.text(name);
    }
}
