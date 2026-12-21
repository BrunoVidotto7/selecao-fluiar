package br.com.fluiar.selecao.controller;

import br.com.fluiar.selecao.dto.ProductTagRequest;
import br.com.fluiar.selecao.dto.ProductTagResponse;
import br.com.fluiar.selecao.security.CurrentOfficeId;
import br.com.fluiar.selecao.service.ProductTagService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/office/tags")
public class ProductTagController {

    private final ProductTagService tagService;

    public ProductTagController(ProductTagService tagService) {
        this.tagService = tagService;
    }

    @GetMapping
    public List<ProductTagResponse> listTags(@CurrentOfficeId UUID officeId) {
        return tagService.list(officeId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductTagResponse createTag(
            @CurrentOfficeId UUID officeId, @Valid @RequestBody ProductTagRequest request) {
        return tagService.create(officeId, request);
    }

    @PutMapping("/{id}")
    public ProductTagResponse renameTag(
            @CurrentOfficeId UUID officeId, @PathVariable UUID id,
            @Valid @RequestBody ProductTagRequest request) {
        return tagService.rename(officeId, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTag(@CurrentOfficeId UUID officeId, @PathVariable UUID id) {
        tagService.delete(officeId, id);
    }
}
