package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.exception.ErrorMessages;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record ListEmailRequest(
        @NotEmpty(message = ErrorMessages.LIST_EMAIL_RECIPIENTS_REQUIRED) List<@NotNull UUID> clientIds) {
}
