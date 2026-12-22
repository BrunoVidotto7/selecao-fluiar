package br.com.fluiar.selecao.dto;
import br.com.fluiar.selecao.model.ProductStoreSync;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record ProductImportRequest(@NotBlank @Size(max=ProductStoreSync.SOURCE_URL_MAX_LENGTH) String url, @Size(max=ProductStoreSync.VARIANT_ID_MAX_LENGTH) String variantId) {
    public ProductImportRequest { url=Inputs.text(url); variantId=Inputs.optionalText(variantId); }
}
