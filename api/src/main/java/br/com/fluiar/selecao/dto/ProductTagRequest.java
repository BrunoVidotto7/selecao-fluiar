package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.model.ProductTag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProductTagRequest(
        @NotBlank(message = ErrorMessages.TAG_NAME_REQUIRED)
        @Size(max = ProductTag.NAME_MAX_LENGTH, message = ErrorMessages.TAG_NAME_TOO_LONG) String name) {

    public ProductTagRequest {
        name = Inputs.text(name);
    }
}
