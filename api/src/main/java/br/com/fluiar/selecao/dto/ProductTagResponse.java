package br.com.fluiar.selecao.dto;

import java.util.UUID;

public record ProductTagResponse(UUID id, String name, long productCount) {
}
