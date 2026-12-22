package br.com.fluiar.selecao.dto;

import br.com.fluiar.selecao.model.ProductClientNote;
import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record ProductClientNotesRequest(@Size(max = ProductClientNote.TEXT_MAX_LENGTH) String clientNotes) {
    public ProductClientNotesRequest {
        clientNotes = Inputs.optionalText(clientNotes);
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ProductClientNotesRequest from(JsonNode body) {
        JsonNode notes = Inputs.onlyField(body, "clientNotes");
        if (!notes.isTextual() && !notes.isNull()) {
            throw new IllegalArgumentException("Expected nullable clientNotes text.");
        }
        return new ProductClientNotesRequest(notes.isNull() ? null : notes.textValue());
    }
}
