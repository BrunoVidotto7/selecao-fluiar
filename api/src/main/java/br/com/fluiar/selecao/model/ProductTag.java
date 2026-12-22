package br.com.fluiar.selecao.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.text.Collator;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "product_tags")
public class ProductTag {

    public static final int NAME_MAX_LENGTH = 60;
    public static final int CUSTOM_DISPLAY_ORDER = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID officeId;

    private String name;

    private String nameKey;

    private int displayOrder = CUSTOM_DISPLAY_ORDER;

    private Instant deletedAt;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected ProductTag() {
    }

    public ProductTag(UUID officeId, String name) {
        this.officeId = officeId;
        this.name = name;
        this.nameKey = keyOf(name);
    }

    /** Lowercase, without accents, with single spaces: two names with the same key are the same tag. */
    public static String keyOf(String name) {
        return ProductCategory.keyOf(name);
    }

    public UUID getId() {
        return id;
    }

    public UUID getOfficeId() {
        return officeId;
    }

    public String getName() {
        return name;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public static Comparator<ProductTag> displayComparator() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        return Comparator.comparingInt(ProductTag::getDisplayOrder)
                .thenComparing(ProductTag::getName, collator);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void rename(String name) {
        this.name = name;
        this.nameKey = keyOf(name);
    }

    public void delete(Instant at) {
        this.deletedAt = at;
    }

    public void restore(String name) {
        rename(name);
        this.deletedAt = null;
    }
}
