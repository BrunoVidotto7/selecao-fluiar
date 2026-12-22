package br.com.fluiar.selecao.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.text.Collator;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "product_categories")
public class ProductCategory {

    public static final int NAME_MAX_LENGTH = 60;
    public static final String DEFAULT_NAME = "Outros";
    public static final int CUSTOM_DISPLAY_ORDER = 500;
    public static final int OUTROS_DISPLAY_ORDER = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID officeId;

    @Column(name = "category_group", nullable = false)
    @Enumerated(EnumType.STRING)
    private CategoryGroup group;

    private String name;

    private String nameKey;

    private int displayOrder = CUSTOM_DISPLAY_ORDER;

    private Instant deletedAt;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected ProductCategory() {
    }

    public ProductCategory(UUID officeId, CategoryGroup group, String name) {
        this.officeId = officeId;
        this.group = group;
        this.name = name;
        this.nameKey = keyOf(name);
    }

    /** Lowercase, without accents, with single spaces: two names with the same key are the same category. */
    public static String keyOf(String name) {
        String withoutAccents = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return withoutAccents.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    public UUID getId() {
        return id;
    }

    public UUID getOfficeId() {
        return officeId;
    }

    public CategoryGroup getGroup() {
        return group;
    }

    public String getName() {
        return name;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public static Comparator<ProductCategory> displayComparator() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        return Comparator.comparing(ProductCategory::getGroup)
                .thenComparingInt(ProductCategory::getDisplayOrder)
                .thenComparing(ProductCategory::getName, collator);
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
