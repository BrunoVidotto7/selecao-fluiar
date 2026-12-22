package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.dto.ProductLinkDto;
import br.com.fluiar.selecao.dto.ProductRequest;
import br.com.fluiar.selecao.dto.ProductResponse;
import br.com.fluiar.selecao.dto.ProductStatusRequest;
import br.com.fluiar.selecao.dto.StoreSyncRequest;
import br.com.fluiar.selecao.exception.ApiException;
import java.math.BigDecimal;
import br.com.fluiar.selecao.model.ProductUnit;
import br.com.fluiar.selecao.exception.ErrorMessages;
import br.com.fluiar.selecao.model.Product;
import br.com.fluiar.selecao.model.ProductCategory;
import br.com.fluiar.selecao.model.ProductLink;
import br.com.fluiar.selecao.model.ProductTag;
import br.com.fluiar.selecao.model.Room;
import br.com.fluiar.selecao.model.ShoppingList;
import br.com.fluiar.selecao.repository.ProductCategoryRepository;
import br.com.fluiar.selecao.repository.ProductClientNoteRepository;
import br.com.fluiar.selecao.repository.ProductRepository;
import br.com.fluiar.selecao.repository.ProductTagRepository;
import br.com.fluiar.selecao.repository.RoomRepository;
import br.com.fluiar.selecao.repository.ShoppingListRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every write first locks the product's list, like the room writes, and only then reads the rooms and products. So it
 * never writes back a product read before another write committed (Hibernate writes every column), never uses a room
 * that a concurrent delete removed, and takes its locks in the same order as the room writes (no deadlock).
 */
@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ListActivityService activity;
    private final StoreBindingService bindings;
    private final TransactionTemplate transactions;

    private static final String ROOM_ID_FIELD = "roomId";
    private static final String CATEGORY_ID_FIELD = "categoryId";
    private static final String TAG_IDS_FIELD = "tagIds";

    private final ProductRepository productRepository;
    private final ProductClientNoteRepository noteRepository;
    private final RoomRepository roomRepository;
    private final ProductCategoryRepository categoryRepository;
    private final ProductTagRepository tagRepository;
    private final ShoppingListRepository listRepository;

    public ProductService(
            ProductRepository productRepository, RoomRepository roomRepository, ShoppingListRepository listRepository, ListActivityService activity, StoreBindingService bindings,
            ProductCategoryRepository categoryRepository, ProductTagRepository tagRepository, ProductClientNoteRepository noteRepository, TransactionTemplate transactions) {
        this.noteRepository = noteRepository;
        this.categoryRepository = categoryRepository;
        this.tagRepository = tagRepository;
        this.transactions = transactions;
        this.bindings = bindings;
        this.activity = activity;
        this.productRepository = productRepository;
        this.roomRepository = roomRepository;
        this.listRepository = listRepository;
    }

    /**
     * Product writes that bind a store page fetch it first, outside any transaction, because the fetch can take
     * seconds and must not hold a pooled connection. A request for another office still answers 404 before the fetch.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ProductResponse create(UUID officeId, UUID listId, ProductRequest request) {
        requireValidQuantity(request.unit(), request.quantity());
        requireBeforeFetch(request, () -> requireListInOffice(officeId, listId));
        var confirmation = bindings.confirm(request);
        return transactions.execute(status -> {
            ShoppingList list = lockList(officeId, listId);
            Room room = roomOfList(request.roomId(), list);

            Product product = new Product(room, categoryFor(officeId, request.categoryId(), null), request.name(), request.quantity(), request.unit(),
                    request.unitPrice(), request.notes(), Boolean.TRUE.equals(request.bought()), linksOf(request));
            List<ProductTag> tags = tagsFor(officeId, request.tagIds(), null);
            product.replaceTags(tags);
            product = productRepository.save(product);
            bindings.apply(product, request, confirmation);
            activity.recordHumanChange(list);
            log.info("product result=created officeId={} listId={} roomId={} productId={} unit={} bought={}",
                    officeId, list.getId(), room.getId(), product.getId(), product.getUnit(), product.isBought());
            if (!tags.isEmpty()) {
                log.info("product.tags result=updated officeId={} productId={} tagCount={}", officeId, product.getId(), tags.size());
            }

            return ProductResponse.of(product);
        });
    }

    public ProductResponse get(UUID officeId, UUID productId) {
        return ProductResponse.of(loadProduct(officeId, productId));
    }

    /** The product only moves between rooms of its own list. The store page is fetched as in {@link #create}. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ProductResponse update(UUID officeId, UUID productId, ProductRequest request) {
        requireValidQuantity(request.unit(), request.quantity());
        requireBeforeFetch(request, () -> requireProductInOffice(officeId, productId));
        var confirmation = bindings.confirm(request);
        return transactions.execute(status -> {
            ShoppingList list = lockListOfProduct(officeId, productId);
            Product product = productRepository.findInOfficeForUpdate(productId, officeId).orElseThrow(ApiException::notFound);
            Room room = roomOfList(request.roomId(), list);
            bindings.apply(product, request, confirmation);
            boolean bought = request.bought() == null ? product.isBought() : request.bought();
            boolean storeOwnsValues = request.storeSync() instanceof StoreSyncRequest.Keep
                    && product.getStoreSync() != null && product.getStoreSync().isEnabled();
            String name = storeOwnsValues ? product.getName() : request.name();
            BigDecimal unitPrice = storeOwnsValues ? product.getUnitPrice() : request.unitPrice();

            List<ProductTag> tags = tagsFor(officeId, request.tagIds(), product);
            Set<UUID> previousTagIds = product.getTags().stream().map(ProductTag::getId).collect(Collectors.toSet());
            product.update(room, categoryFor(officeId, request.categoryId(), product), name, request.quantity(), request.unit(), unitPrice, request.notes(),
                    bought, linksOf(request));
            product.replaceTags(tags);
            activity.recordHumanChange(list);
            log.info("product result=updated officeId={} listId={} roomId={} productId={} unit={} bought={}",
                    officeId, list.getId(), room.getId(), product.getId(), product.getUnit(), product.isBought());
            if (!previousTagIds.equals(new HashSet<>(request.tagIds()))) {
                log.info("product.tags result=updated officeId={} productId={} tagCount={}", officeId, product.getId(), tags.size());
            }

            return ProductResponse.of(product);
        });
    }

    /** Only a binding fetches the store page; other writes get the same 404 from their own list lock. */
    private void requireBeforeFetch(ProductRequest request, Runnable access) {
        if (request.storeSync() instanceof StoreSyncRequest.Bind) {
            transactions.executeWithoutResult(status -> access.run());
        }
    }

    private static void requireValidQuantity(ProductUnit unit, BigDecimal quantity) {
        if (!unit.accepts(quantity)) {
            throw ApiException.invalidField("quantity", unit.invalidQuantityMessage());
        }
    }

    @Transactional
    public ProductResponse updateStatus(UUID officeId, UUID productId, ProductStatusRequest request) {
        ShoppingList list = lockListOfProduct(officeId, productId);
        Product product = productRepository.findInOfficeForUpdate(productId, officeId).orElseThrow(ApiException::notFound);

        boolean previousBought = product.isBought();
        if (request.quantity() != null) {
            requireValidQuantity(product.getUnit(), request.quantity());
        }
        if (request.bought() != null) {
            product.markBought(request.bought());
        }
        if (request.quantity() != null) {
            product.changeQuantity(request.quantity());
        }
        activity.recordHumanChange(list);
        if (request.bought() != null) {
            log.info("product.purchase actor=admin officeId={} listId={} productId={} bought={} changed={}",
                    officeId, list.getId(), productId, product.isBought(), previousBought != product.isBought());
        }
        if (request.quantity() != null) {
            log.info("product result=quantity_updated officeId={} listId={} productId={}",
                    officeId, list.getId(), productId);
        }

        return ProductResponse.of(product);
    }

    @Transactional
    public void deleteClientNote(UUID officeId, UUID productId, UUID clientId) {
        ShoppingList list = lockListOfProduct(officeId, productId);

        if (noteRepository.deleteInOffice(productId, clientId, officeId) == 0) {
            throw ApiException.notFound();
        }
        log.info("list.client_note result=deleted officeId={} productId={} clientId={}", officeId, productId, clientId);

        activity.recordHumanChange(list);
    }

    /** The database deletes the product's links and image with it. */
    @Transactional
    public void delete(UUID officeId, UUID productId) {
        ShoppingList list = lockListOfProduct(officeId, productId);

        int deleted = productRepository.deleteInList(productId, list);
        if (deleted == 0) {
            throw ApiException.notFound();
        }

        activity.recordHumanChange(list);
        log.info("product result=deleted officeId={} listId={} productId={}", officeId, list.getId(), productId);
    }

    private ShoppingList lockList(UUID officeId, UUID listId) {
        return listRepository.findInOfficeForUpdate(listId, officeId).orElseThrow(ApiException::notFound);
    }

    private ShoppingList lockListOfProduct(UUID officeId, UUID productId) {
        return listRepository.findByProductInOfficeForUpdate(productId, officeId).orElseThrow(ApiException::notFound);
    }

    private void requireListInOffice(UUID officeId, UUID listId) {
        listRepository.findInOffice(listId, officeId).orElseThrow(ApiException::notFound);
    }

    private void requireProductInOffice(UUID officeId, UUID productId) {
        loadProduct(officeId, productId);
    }

    private Product loadProduct(UUID officeId, UUID productId) {
        return productRepository.findInOffice(productId, officeId).orElseThrow(ApiException::notFound);
    }

    /** The room id comes in the request body, so a room outside the list is a field error (400), not a 404. */
    private Room roomOfList(UUID roomId, ShoppingList list) {
        return roomRepository.findById(roomId)
                .filter(room -> room.getList().getId().equals(list.getId()))
                .orElseThrow(() -> ApiException.invalidField(ROOM_ID_FIELD, ErrorMessages.ROOM_NOT_IN_LIST));
    }

    /** Keeping the current category is always allowed, even deleted; choosing another needs an active one of the office. */
    private ProductCategory categoryFor(UUID officeId, UUID categoryId, Product current) {
        if (current != null && current.getCategory().getId().equals(categoryId)) {
            return current.getCategory();
        }
        return categoryRepository.findByIdAndOfficeIdAndDeletedAtIsNull(categoryId, officeId)
                .orElseThrow(() -> ApiException.invalidField(CATEGORY_ID_FIELD, ErrorMessages.CATEGORY_NOT_IN_OFFICE));
    }

    /** Keeping an already attached tag is always allowed, even deleted; adding another needs an active one of the office. */
    private List<ProductTag> tagsFor(UUID officeId, List<UUID> tagIds, Product current) {
        if (tagIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, ProductTag> existing = current == null
                ? Map.of()
                : current.getTags().stream().collect(Collectors.toMap(ProductTag::getId, Function.identity()));
        List<ProductTag> resolved = new ArrayList<>(tagIds.size());
        List<UUID> newIds = new ArrayList<>();
        for (UUID id : tagIds) {
            ProductTag kept = existing.get(id);
            if (kept != null) {
                resolved.add(kept);
            } else {
                newIds.add(id);
            }
        }
        if (!newIds.isEmpty()) {
            List<ProductTag> found = tagRepository.findByIdInAndOfficeIdAndDeletedAtIsNull(newIds, officeId);
            if (found.size() != newIds.size()) {
                throw ApiException.invalidField(TAG_IDS_FIELD, ErrorMessages.TAG_NOT_IN_OFFICE);
            }
            resolved.addAll(found);
        }
        return resolved;
    }

    private static List<ProductLink> linksOf(ProductRequest request) {
        return request.links().stream().map(ProductLinkDto::toModel).toList();
    }
}
