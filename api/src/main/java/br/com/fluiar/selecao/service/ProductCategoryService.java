package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.dto.ProductCategoryRenameRequest;
import br.com.fluiar.selecao.dto.ProductCategoryRequest;
import br.com.fluiar.selecao.dto.ProductCategoryResponse;
import br.com.fluiar.selecao.exception.ApiException;
import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.model.ProductCategory;
import br.com.fluiar.selecao.repository.OfficeRepository;
import br.com.fluiar.selecao.repository.ProductCategoryRepository;
import br.com.fluiar.selecao.repository.ProductRepository;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductCategoryService {

    private static final Logger log = LoggerFactory.getLogger(ProductCategoryService.class);
    private static final String NAME_FIELD = "name";

    private final ProductCategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final OfficeRepository officeRepository;
    private final Clock clock;

    public ProductCategoryService(ProductCategoryRepository categoryRepository, ProductRepository productRepository,
            OfficeRepository officeRepository, Clock clock) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.officeRepository = officeRepository;
        this.clock = clock;
    }

    public List<ProductCategoryResponse> list(UUID officeId) {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        return categoryRepository.findActiveOrderedSummaries(officeId).stream()
                .sorted(Comparator.comparing(ProductCategoryRepository.OrderedSummary::group)
                        .thenComparingInt(ProductCategoryRepository.OrderedSummary::displayOrder)
                        .thenComparing(ProductCategoryRepository.OrderedSummary::name, collator))
                .map(summary -> new ProductCategoryResponse(
                        summary.id(), summary.group(), summary.name(), summary.productCount()))
                .toList();
    }

    /** A name that belonged to a deleted category in the same group brings that category back, with its products. */
    @Transactional
    public ProductCategoryResponse create(UUID officeId, ProductCategoryRequest request) {
        // The office-row lock serializes name races; the unique key on (office_id, category_group, name_key) stays as the safety net.
        officeRepository.lockById(officeId);
        String key = ProductCategory.keyOf(request.name());
        ProductCategory category = categoryRepository.findByOfficeIdAndGroupAndNameKey(officeId, request.group(), key)
                .orElse(null);
        String outcome;
        if (category == null) {
            category = categoryRepository.saveAndFlush(new ProductCategory(officeId, request.group(), request.name()));
            outcome = "created";
        } else if (category.isDeleted()) {
            category.restore(request.name());
            categoryRepository.flush();
            outcome = "restored";
        } else {
            throw nameInUse();
        }
        log.info("office.category result={} officeId={} categoryId={} group={}",
                outcome, officeId, category.getId(), category.getGroup());
        return respond(category);
    }

    @Transactional
    public ProductCategoryResponse rename(UUID officeId, UUID id, ProductCategoryRenameRequest request) {
        officeRepository.lockById(officeId);
        ProductCategory category = categoryRepository.findActiveForUpdate(id, officeId)
                .orElseThrow(ApiException::notFound);
        boolean keyTaken = categoryRepository
                .findByOfficeIdAndGroupAndNameKey(officeId, category.getGroup(), ProductCategory.keyOf(request.name()))
                .filter(other -> !other.getId().equals(id))
                .isPresent();
        if (keyTaken) {
            throw nameInUse();
        }
        category.rename(request.name());
        categoryRepository.flush();
        log.info("office.category result=renamed officeId={} categoryId={} group={}",
                officeId, category.getId(), category.getGroup());
        return respond(category);
    }

    @Transactional
    public void delete(UUID officeId, UUID id) {
        ProductCategory category = categoryRepository.findActiveForUpdate(id, officeId)
                .orElseThrow(ApiException::notFound);
        category.delete(Instant.now(clock));
        log.info("office.category result=deleted officeId={} categoryId={} group={}",
                officeId, category.getId(), category.getGroup());
    }

    private ProductCategoryResponse respond(ProductCategory category) {
        return new ProductCategoryResponse(
                category.getId(), category.getGroup(), category.getName(),
                productRepository.countByCategoryId(category.getId()));
    }

    private static ApiException nameInUse() {
        return ApiException.conflict(NAME_FIELD, ErrorMessages.CATEGORY_NAME_IN_USE);
    }
}
