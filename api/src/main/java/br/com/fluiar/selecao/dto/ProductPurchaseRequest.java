package br.com.fluiar.selecao.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record ProductPurchaseRequest(@NotNull Boolean bought) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ProductPurchaseRequest from(JsonNode body) {
        JsonNode bought = Inputs.onlyField(body, "bought");
        if (!bought.isBoolean()) {
            throw new IllegalArgumentException("Expected a bought boolean.");
        }
        return new ProductPurchaseRequest(bought.booleanValue());
    }
}
