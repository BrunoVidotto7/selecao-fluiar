package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.dto.ProductTagRequest;
import br.com.fluiar.selecao.dto.ProductTagResponse;
import br.com.fluiar.selecao.exception.ApiException;
import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.model.ProductTag;
import br.com.fluiar.selecao.repository.OfficeRepository;
import br.com.fluiar.selecao.repository.ProductTagRepository;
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
public class ProductTagService {

    private static final Logger log = LoggerFactory.getLogger(ProductTagService.class);
    private static final String NAME_FIELD = "name";

    private final ProductTagRepository tagRepository;
    private final OfficeRepository officeRepository;
    private final Clock clock;

    public ProductTagService(ProductTagRepository tagRepository, OfficeRepository officeRepository, Clock clock) {
        this.tagRepository = tagRepository;
        this.officeRepository = officeRepository;
        this.clock = clock;
    }

    public List<ProductTagResponse> list(UUID officeId) {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        return tagRepository.findActiveOrderedSummaries(officeId).stream()
                .sorted(Comparator.comparingInt(ProductTagRepository.OrderedSummary::displayOrder)
                        .thenComparing(ProductTagRepository.OrderedSummary::name, collator))
                .map(summary -> new ProductTagResponse(summary.id(), summary.name(), summary.productCount()))
                .toList();
    }

    /** A name that belonged to a deleted tag brings that tag back, with its products. */
    @Transactional
    public ProductTagResponse create(UUID officeId, ProductTagRequest request) {
        // The office-row lock serializes name races; the unique key on (office_id, name_key) stays as the safety net.
        officeRepository.lockById(officeId);
        String key = ProductTag.keyOf(request.name());
        ProductTag tag = tagRepository.findByOfficeIdAndNameKey(officeId, key).orElse(null);
        String outcome;
        if (tag == null) {
            tag = tagRepository.saveAndFlush(new ProductTag(officeId, request.name()));
            outcome = "created";
        } else if (tag.isDeleted()) {
            tag.restore(request.name());
            tagRepository.flush();
            outcome = "restored";
        } else {
            throw nameInUse();
        }
        log.info("office.tag result={} officeId={} tagId={}", outcome, officeId, tag.getId());
        return respond(tag);
    }

    @Transactional
    public ProductTagResponse rename(UUID officeId, UUID id, ProductTagRequest request) {
        officeRepository.lockById(officeId);
        ProductTag tag = tagRepository.findActiveForUpdate(id, officeId)
                .orElseThrow(ApiException::notFound);
        boolean keyTaken = tagRepository
                .findByOfficeIdAndNameKey(officeId, ProductTag.keyOf(request.name()))
                .filter(other -> !other.getId().equals(id))
                .isPresent();
        if (keyTaken) {
            throw nameInUse();
        }
        tag.rename(request.name());
        tagRepository.flush();
        log.info("office.tag result=renamed officeId={} tagId={}", officeId, tag.getId());
        return respond(tag);
    }

    @Transactional
    public void delete(UUID officeId, UUID id) {
        ProductTag tag = tagRepository.findActiveForUpdate(id, officeId)
                .orElseThrow(ApiException::notFound);
        tag.delete(Instant.now(clock));
        log.info("office.tag result=deleted officeId={} tagId={}", officeId, tag.getId());
    }

    private ProductTagResponse respond(ProductTag tag) {
        return new ProductTagResponse(tag.getId(), tag.getName(), tagRepository.countProducts(tag.getId()));
    }

    private static ApiException nameInUse() {
        return ApiException.conflict(NAME_FIELD, ErrorMessages.TAG_NAME_IN_USE);
    }
}
