package br.com.fluiar.selecao.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import tools.jackson.databind.JsonNode;

public record InvitationAcceptRequest(@ValidPassword String password) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static InvitationAcceptRequest from(JsonNode body) {
        JsonNode password = Inputs.onlyField(body, "password");
        if (!password.isTextual()) {
            throw new IllegalArgumentException("Expected a password string.");
        }
        return new InvitationAcceptRequest(password.textValue());
    }
}
