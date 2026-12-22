package br.com.fluiar.selecao.repository;

import br.com.fluiar.selecao.model.ProductImage;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProductImageRepository extends JpaRepository<ProductImage, UUID> {

    /** Compares by digest in the database, so the stored bytes are not loaded. */
    @Query(value = "select exists(select 1 from product_images where product_id = :productId and content_type = :contentType and sha256(data) = :sha256)",
            nativeQuery = true)
    boolean holds(UUID productId, String contentType, byte[] sha256);

    /**
     * The bulk delete runs right away; with {@code delete(entity)}, Hibernate would insert the new image before
     * deleting the old one at flush time and violate {@code uk_product_images_product}.
     */
    @Modifying
    @Query("delete from ProductImage i where i.productId = :productId")
    void deleteByProductId(UUID productId);

    /** A product keeps a single image; the new one gets a new id. */
    default ProductImage replace(UUID productId, String contentType, byte[] data) {
        deleteByProductId(productId);
        return saveAndFlush(new ProductImage(productId, contentType, data));
    }
}
